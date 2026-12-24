package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.databind.JsonNode
import de.topicelite.admin_panel.i18n.UiMessage
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Live data of **one** txAdmin (status, console, server log): one Socket.io connection, any number of
 * browsers via SSE. Connected only while someone is watching ([IDLE_CLOSE]). After every (re)connect the
 * first `consoleData`/`logData` from txAdmin is the full buffer, not an increment.
 */
class TxAdminLiveHub(private val client: TxAdminClient) {

    companion object {
        private val IDLE_CLOSE: Duration = Duration.ofSeconds(60)
        private val RECONNECT_DELAY: Duration = Duration.ofSeconds(5)
        /**
         * Wait longer after a **failed login**: txAdmin locks `/auth/password` for 15 minutes per IP after a few
         * failed attempts. Retrying every 5 s only keeps the lock alive.
         */
        private val LOGIN_FAILURE_DELAY: Duration = Duration.ofSeconds(60)
        /** txAdmin sends the status regularly; an older one counts as lost. */
        private val STATUS_FRESH_FOR: Duration = Duration.ofSeconds(15)
        private const val CONSOLE_MAX_CHARS = 400_000
        private const val SERVER_LOG_MAX = 2_000
        private const val SSE_TIMEOUT_MS = 10 * 60 * 1000L
        private const val POLL_INTERVAL_MS = 100L
        private const val STATUS_WAIT_MS = 3_000L
        private const val BUFFER_WAIT_MS = 5_000L
        private const val EMIT_WAIT_MS = 5_000L
        val ROOMS = listOf("status", "liveconsole", "serverlog")
    }

    /**
     * An entry of the server log (`{ts, type, src: {id, name}, msg}`). Typed instead of `JsonNode`: Spring
     * Boot 4 writes with Jackson 3 and cannot serialize a Jackson 2 `JsonNode`.
     */
    data class ServerLogEntry(val ts: Long, val type: String, val srcId: String?, val srcName: String, val msg: String) {
        companion object {
            fun of(node: JsonNode): ServerLogEntry {
                val id = node.path("src").path("id")
                return ServerLogEntry(
                    ts = node.path("ts").asLong(0),
                    type = node.path("type").asText(""),
                    srcId = if (id.isTextual) id.asText() else null,
                    srcName = node.path("src").path("name").asText(""),
                    msg = node.path("msg").asText(""),
                )
            }
        }
    }

    private data class Subscriber(val emitter: SseEmitter, val console: Boolean, val serverLog: Boolean)

    /** Status as the page shows it. [nextRestartAt] is absolute (epoch ms), not relative. */
    data class StatusView(
        val connected: Boolean,
        val error: String?,
        val hasStatus: Boolean,
        val serverName: String = "",
        val running: Boolean = false,
        val idle: Boolean = true,
        val health: String = "OFFLINE",
        val healthReason: String = "",
        val uptimeMs: Long = 0,
        val nextRestartAt: Long? = null,
        val nextSkip: Boolean = false,
        val nextIsTemp: Boolean = false,
    ) {
        companion object {
            /** From the status packet [st], received at [receivedAt]. */
            internal fun of(st: JsonNode, receivedAt: Instant, connected: Boolean, error: String?): StatusView {
                val scheduler = st.path("scheduler")
                val rel = scheduler.path("nextRelativeMs")
                // txAdmin counts relative to the start of the current minute (setSeconds(0, 0)).
                val nextAt = if (rel.isNumber) {
                    receivedAt.truncatedTo(ChronoUnit.MINUTES).toEpochMilli() + rel.asLong()
                } else null
                return StatusView(
                    connected = connected,
                    error = error,
                    hasStatus = true,
                    serverName = st.path("server").path("name").asText(""),
                    running = st.path("runner").path("isChildAlive").asBoolean(false),
                    idle = st.path("runner").path("isIdle").asBoolean(true),
                    health = st.path("server").path("health").asText("OFFLINE"),
                    healthReason = st.path("server").path("healthReason").asText(""),
                    uptimeMs = st.path("server").path("uptime").asLong(0),
                    nextRestartAt = nextAt,
                    nextSkip = scheduler.path("nextSkip").asBoolean(false),
                    nextIsTemp = scheduler.path("nextIsTemp").asBoolean(false),
                )
            }
        }
    }

    private val logger = LoggerFactory.getLogger(TxAdminLiveHub::class.java)
    private val subscribers = CopyOnWriteArrayList<Subscriber>()

    @Volatile private var socket: TxAdminSocket? = null
    @Volatile private var generation = 0
    @Volatile private var connected = false
    @Volatile private var connectionError: String? = null
    /**
     * The same error for the page: `unreachable`, `session-expired`, `shutting-down` or `closed`, plus the
     * technical detail. All browsers share this hub, so each browser builds the text (`txadmin.js`,
     * `js.txadmin.conn.*`) in its viewer's language; [connectionError] is the English text for the API.
     */
    @Volatile private var connectionErrorKey: String? = null
    @Volatile private var connectionErrorDetail: String? = null
    @Volatile private var lastStatus: JsonNode? = null
    @Volatile private var lastStatusAt: Instant = Instant.EPOCH
    @Volatile private var lastUse: Instant = Instant.EPOCH
    @Volatile private var nextConnectAttempt: Instant = Instant.EPOCH

    // Buffers: access only under synchronized(this), sending to the browsers too, so a new subscriber
    // never gets an increment twice (snapshot plus the same chunk right after).
    private val console = ConsoleBuffer(CONSOLE_MAX_CHARS)
    private val serverLog = ServerLogBuffer(SERVER_LOG_MAX)
    private var consoleInitPending = true
    private var logInitPending = true

    val isConnected: Boolean
        get() = connected

    fun subscribe(console: Boolean, serverLog: Boolean): SseEmitter {
        val emitter = SseEmitter(SSE_TIMEOUT_MS)
        val sub = Subscriber(emitter, console, serverLog)
        emitter.onCompletion { subscribers.remove(sub) }
        emitter.onTimeout { subscribers.remove(sub) }
        emitter.onError { subscribers.remove(sub) }
        subscribers.add(sub)
        touch()

        synchronized(this) {
            send(sub, "conn", connView())
            lastStatus?.let { send(sub, "status", statusView()) }
            if (console) send(sub, "console-reset", textPayload(this.console.toString()))
            if (serverLog) send(sub, "log-reset", this.serverLog.toList())
        }
        ensureConnected()
        return emitter
    }

    /**
     * Start time of the FXServer from the uptime in the last fresh status. Null when txAdmin does not answer
     * or the server is not running. Counted from when the status was received, not from now.
     */
    fun serverStartedAt(waitMs: Long = BUFFER_WAIT_MS): Instant? {
        status(waitMs)
        val st = lastStatus ?: return null
        if (!freshStatus()) return null
        if (!st.path("runner").path("isChildAlive").asBoolean(false)) return null
        val uptime = st.path("server").path("uptime").asLong(0)
        if (uptime <= 0) return null
        return lastStatusAt.minusMillis(uptime)
    }

    /** Current status; connects if needed and waits up to [waitMs] for the first status packet. */
    fun status(waitMs: Long = STATUS_WAIT_MS): StatusView {
        awaitConnection(waitMs) { freshStatus() }
        return statusView()
    }

    /**
     * Snapshot for the API (`/api/v1/txadmin/{server}/console`, `…/logs/server`): connects if needed and
     * waits up to [waitMs] until txAdmin has sent the buffer. [maxChars] or [maxEntries] = the tail of it.
     */
    fun consoleTail(maxChars: Int, waitMs: Long = BUFFER_WAIT_MS): String {
        awaitConnection(waitMs) { synchronized(this) { !consoleInitPending } }
        synchronized(this) {
            return console.tail(maxChars)
        }
    }

    fun serverLogTail(maxEntries: Int, waitMs: Long = BUFFER_WAIT_MS): List<ServerLogEntry> {
        awaitConnection(waitMs) { synchronized(this) { !logInitPending } }
        synchronized(this) {
            return serverLog.tail(maxEntries)
        }
    }

    /** Connects if needed and waits up to [waitMs] for [ready]; gives up as soon as the connection attempt failed. */
    private fun awaitConnection(waitMs: Long, ready: () -> Boolean) {
        touch()
        ensureConnected()
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline && !ready()) {
            if (!connected && connectionError != null && socket == null) break
            Thread.sleep(POLL_INTERVAL_MS)
        }
    }

    /** Socket.io event to txAdmin, e.g. a console command. Connects if needed. */
    fun emit(event: String, arg: Any) {
        touch()
        ensureConnected()
        val deadline = System.currentTimeMillis() + EMIT_WAIT_MS
        while (!connected && System.currentTimeMillis() < deadline) Thread.sleep(POLL_INTERVAL_MS)
        val s = socket
        if (s == null || !connected) {
            throw connectionError?.let { IllegalStateException(it) } ?: TxAdminException(UiMessage("txadmin.client.no-live"), "No live connection to txAdmin.")
        }
        s.emit(event, arg)
    }

    /** Called every few seconds by [TxAdminService]: reconnect, or close when unused. */
    fun watchdog(keepalive: Boolean) {
        if (subscribers.isNotEmpty()) {
            touch()
            if (socket == null) ensureConnected()
            if (keepalive) sendKeepalive()
        } else if (socket != null && Duration.between(lastUse, Instant.now()) > IDLE_CLOSE) {
            logger.debug("txAdmin {}: nobody is watching, closing the live connection", client.connection.serverKey)
            close()
        }
    }

    private fun sendKeepalive() {
        subscribers.forEach { sub ->
            try {
                sub.emitter.send(SseEmitter.event().comment("keepalive"))
            } catch (_: Exception) {
                subscribers.remove(sub)
            }
        }
    }

    /** The server is gone or has new credentials: the browsers reconnect and find the new hub. */
    fun shutdown() {
        close()
        subscribers.forEach { runCatching { it.emitter.complete() } }
        subscribers.clear()
    }

    fun close() {
        val s = socket
        socket = null
        connected = false
        generation++
        s?.close()
    }

    private fun touch() {
        lastUse = Instant.now()
    }

    private fun freshStatus(): Boolean =
        lastStatus != null && connected && Duration.between(lastStatusAt, Instant.now()) < STATUS_FRESH_FOR

    /** Own lock instead of `this`: the login can take seconds and must not block the buffers. */
    private val connectLock = Any()

    private fun ensureConnected() {
        synchronized(connectLock) {
            if (socket != null || !client.configured) return
            val now = Instant.now()
            if (now.isBefore(nextConnectAttempt)) return
            nextConnectAttempt = now.plus(RECONNECT_DELAY)

            try {
                val cookie = client.sessionCookie()
                val gen = ++generation
                synchronized(this) {
                    consoleInitPending = true
                    logInitPending = true
                }
                val s = TxAdminSocket(client.baseUrl, cookie, ROOMS, Listener(gen), client.connection.serverKey)
                socket = s
                s.start()
            } catch (e: Exception) {
                nextConnectAttempt = Instant.now().plus(LOGIN_FAILURE_DELAY)
                setError("unreachable", e.message ?: "", "txAdmin cannot be reached: ${e.message}")
                logger.warn("txAdmin {}: live connection failed: {}", client.connection.serverKey, e.message)
                broadcastConn()
            }
        }
    }

    private inner class Listener(private val gen: Int) : TxAdminSocket.Listener {
        private val current: Boolean
            get() = gen == generation

        override fun onConnected() {
            if (!current) return
            connected = true
            setError(null, null, null)
            broadcastConn()
        }

        override fun onEvent(event: String, data: JsonNode?) {
            if (!current) return
            when (event) {
                "status" -> {
                    lastStatus = data
                    lastStatusAt = Instant.now()
                    broadcast("status", statusView())
                }
                // ANSI colours stay in; the browser renders them (txadmin.js → ansiRenderer).
                "consoleData" -> onConsole(data?.asText() ?: "")
                "logData" -> onServerLog(data)
                "logout" -> onLogout()
                "txAdminShuttingDown" -> setError("shutting-down", null, "txAdmin is shutting down.")
            }
        }

        /** Session dropped (password changed, txAdmin restart): reconnect with a fresh login. */
        private fun onLogout() {
            client.invalidate()
            setError("session-expired", null, "The txAdmin session expired — reconnecting.")
            nextConnectAttempt = Instant.EPOCH
            socket?.close()
        }

        /**
         * Only unexpected disconnects arrive here; [close] bumps the generation first. The session is then
         * usually gone too (txAdmin restart): drop the cookie so the next attempt logs in fresh right away
         * instead of trying the old cookie first.
         */
        override fun onClosed(reason: String) {
            if (!current) return
            client.invalidate()
            socket = null
            connected = false
            if (connectionError == null) setError("closed", reason, reason)
            broadcastConn()
        }
    }

    private fun onConsole(text: String) {
        synchronized(this) {
            if (consoleInitPending) {
                consoleInitPending = false
                console.reset(text)
                subscribers.filter { it.console }.forEach { send(it, "console-reset", textPayload(console.toString())) }
            } else if (text.isNotEmpty()) {
                console.append(text)
                subscribers.filter { it.console }.forEach { send(it, "console", textPayload(text)) }
            }
        }
    }

    private fun onServerLog(data: JsonNode?) {
        synchronized(this) {
            val entries = data?.takeIf { it.isArray }?.map { ServerLogEntry.of(it) } ?: emptyList()
            if (logInitPending) {
                logInitPending = false
                serverLog.reset(entries)
                subscribers.filter { it.serverLog }.forEach { send(it, "log-reset", serverLog.toList()) }
            } else if (entries.isNotEmpty()) {
                serverLog.addAll(entries)
                subscribers.filter { it.serverLog }.forEach { send(it, "log", entries) }
            }
        }
    }

    /** Send texts as an object; a bare string would bypass the JSON converter and go out raw. */
    private fun textPayload(value: String): Map<String, String> = mapOf("text" to value)

    private fun setError(key: String?, detail: String?, text: String?) {
        connectionErrorKey = key
        connectionErrorDetail = detail
        connectionError = text
    }

    private fun connView(): Map<String, Any?> = mapOf(
        "connected" to connected,
        "error" to connectionError,
        "errorKey" to connectionErrorKey,
        "errorDetail" to connectionErrorDetail,
    )

    fun statusView(): StatusView {
        val st = lastStatus ?: return StatusView(connected, connectionError, hasStatus = false)
        return StatusView.of(st, lastStatusAt, connected, connectionError)
    }

    private fun broadcastConn() {
        val view = connView()
        subscribers.forEach { send(it, "conn", view) }
    }

    private fun broadcast(event: String, data: Any) {
        subscribers.forEach { send(it, event, data) }
    }

    private fun send(sub: Subscriber, event: String, data: Any) {
        try {
            sub.emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON))
        } catch (_: Exception) {
            subscribers.remove(sub)
        }
    }
}
