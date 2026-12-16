package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.databind.JsonNode
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Live-Daten **eines** txAdmin (Status, Konsole, Server-Log) — eine Socket.io-Verbindung, beliebig
 * viele Browser per SSE. Verbunden nur, solange jemand zusieht ([IDLE_CLOSE]). Das erste
 * `consoleData`/`logData` nach jedem (Neu-)Verbinden ist bei txAdmin der komplette Puffer, kein Zuwachs.
 */
class TxAdminLiveHub(private val client: TxAdminClient) {

    companion object {
        private val IDLE_CLOSE: Duration = Duration.ofSeconds(60)
        private val RECONNECT_DELAY: Duration = Duration.ofSeconds(5)
        /**
         * Nach einem **fehlgeschlagenen Login** länger warten: txAdmin sperrt `/auth/password` nach ein
         * paar Fehlversuchen für 15 Minuten je IP. Alle 5 s neu zu versuchen, hält die Sperre nur am Leben.
         */
        private val LOGIN_FAILURE_DELAY: Duration = Duration.ofSeconds(60)
        /** txAdmin schickt den Status regelmäßig; ein älterer gilt als verloren. */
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
     * Ein Eintrag im Server-Log (`{ts, type, src: {id, name}, msg}`). Typisiert statt `JsonNode`:
     * Spring Boot 4 schreibt mit Jackson 3 und kann kein Jackson-2-`JsonNode` ausgeben.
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

    /** Status, wie ihn die Seite anzeigt. [nextRestartAt] ist absolut (Epoch-ms), nicht relativ. */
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
            /** Aus dem Status-Paket [st], empfangen um [receivedAt]. */
            internal fun of(st: JsonNode, receivedAt: Instant, connected: Boolean, error: String?): StatusView {
                val scheduler = st.path("scheduler")
                val rel = scheduler.path("nextRelativeMs")
                // txAdmin rechnet relativ zum Beginn der laufenden Minute (setSeconds(0, 0)).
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
     * Derselbe Fehler für die Seite: `unreachable`, `session-expired`, `shutting-down` oder `closed`, dazu
     * das technische Detail. Alle Browser teilen sich diesen Hub, deshalb baut der Browser den Text
     * (`txadmin.js`, `js.txadmin.conn.*`) in der Sprache jedes Betrachters; [connectionError] bleibt der
     * deutsche Text für die API.
     */
    @Volatile private var connectionErrorKey: String? = null
    @Volatile private var connectionErrorDetail: String? = null
    @Volatile private var lastStatus: JsonNode? = null
    @Volatile private var lastStatusAt: Instant = Instant.EPOCH
    @Volatile private var lastUse: Instant = Instant.EPOCH
    @Volatile private var nextConnectAttempt: Instant = Instant.EPOCH

    // Puffer — Zugriff nur unter synchronized(this), Versand an die Browser ebenfalls, damit ein
    // neuer Abonnent keinen Zuwachs doppelt bekommt (Schnappschuss + gleich danach derselbe Chunk).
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
     * Startzeit des FXServer aus der Laufzeit im letzten frischen Status. Null, wenn txAdmin nicht
     * antwortet oder der Server nicht läuft. Gerechnet ab dem Empfang des Status, nicht ab jetzt.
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

    /** Aktueller Status; verbindet bei Bedarf und wartet bis zu [waitMs] auf das erste Status-Paket. */
    fun status(waitMs: Long = STATUS_WAIT_MS): StatusView {
        awaitConnection(waitMs) { freshStatus() }
        return statusView()
    }

    /**
     * Schnappschuss für die API (`/api/v1/txadmin/{server}/console`, `…/logs/server`): verbindet bei Bedarf und wartet
     * bis zu [waitMs], bis txAdmin den Puffer geschickt hat. [maxChars] bzw. [maxEntries] = das Ende davon.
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

    /** Verbindet bei Bedarf und wartet bis zu [waitMs] auf [ready]; gibt auf, sobald der Verbindungsversuch gescheitert ist. */
    private fun awaitConnection(waitMs: Long, ready: () -> Boolean) {
        touch()
        ensureConnected()
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline && !ready()) {
            if (!connected && connectionError != null && socket == null) break
            Thread.sleep(POLL_INTERVAL_MS)
        }
    }

    /** Socket.io-Ereignis an txAdmin, z. B. ein Konsolenbefehl. Verbindet bei Bedarf. */
    fun emit(event: String, arg: Any) {
        touch()
        ensureConnected()
        val deadline = System.currentTimeMillis() + EMIT_WAIT_MS
        while (!connected && System.currentTimeMillis() < deadline) Thread.sleep(POLL_INTERVAL_MS)
        val s = socket
        if (s == null || !connected) {
            throw IllegalStateException(connectionError ?: "Keine Live-Verbindung zu txAdmin.")
        }
        s.emit(event, arg)
    }

    /** Alle paar Sekunden vom [TxAdminService] aufgerufen: neu verbinden bzw. ungenutzt schließen. */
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

    /** Der Server ist weg oder hat einen neuen Zugang: Die Browser verbinden neu und finden den neuen Hub. */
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

    /** Eigene Sperre statt `this`: der Login kann Sekunden dauern und soll die Puffer nicht blockieren. */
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
                setError("unreachable", e.message ?: "", "txAdmin nicht erreichbar: ${e.message}")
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
                // ANSI-Farben bleiben drin — die färbt der Browser ein (txadmin.js → ansiRenderer).
                "consoleData" -> onConsole(data?.asText() ?: "")
                "logData" -> onServerLog(data)
                "logout" -> onLogout()
                "txAdminShuttingDown" -> setError("shutting-down", null, "txAdmin fährt herunter.")
            }
        }

        /** Sitzung verworfen (Passwort geändert, txAdmin-Neustart) — mit frischem Login neu. */
        private fun onLogout() {
            client.invalidate()
            setError("session-expired", null, "txAdmin-Sitzung abgelaufen — verbinde neu.")
            nextConnectAttempt = Instant.EPOCH
            socket?.close()
        }

        /**
         * Nur unerwartete Abbrüche kommen hier an — [close] zählt die Generation vorher hoch. Dann ist die
         * Sitzung meist mit weg (txAdmin-Neustart): Cookie verwerfen, damit der nächste Versuch gleich
         * frisch anmeldet statt es erst mit dem alten Cookie zu probieren.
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

    /** Texte als Objekt verschicken — ein nackter String ginge am JSON-Konverter vorbei roh raus. */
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
