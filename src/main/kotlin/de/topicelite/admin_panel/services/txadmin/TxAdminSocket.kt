package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.i18n.UiMessage
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.ThreadLocalRandom

/**
 * Minimal Socket.io client (Engine.IO v4, **long polling only**) for txAdmin's live data; a WebSocket
 * upgrade never reaches txAdmin.
 *
 * The rooms (`rooms=status,liveconsole,…`) and the session cookie belong in the **handshake**: txAdmin
 * reads `socket.handshake.query` and `.headers.cookie`, nothing later.
 *
 * POSTs must not overlap: Engine.IO closes the connection on "data request overlap". Pong (reader
 * thread) and [emit] (request thread) therefore go through [postLock].
 */
class TxAdminSocket(
    private val baseUrl: String,
    private val cookie: String,
    private val rooms: List<String>,
    private val listener: Listener,
    private val logName: String,
) {
    interface Listener {
        fun onConnected()
        fun onEvent(event: String, data: JsonNode?)
        fun onClosed(reason: String)
    }

    private val logger = LoggerFactory.getLogger(TxAdminSocket::class.java)
    private val mapper = jacksonObjectMapper()
    private val http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()
    private val postLock = Any()

    @Volatile private var sid: String? = null
    @Volatile private var running = false
    private var pollTimeout: Duration = Duration.ofSeconds(60)

    val alive: Boolean
        get() = running

    fun start() {
        running = true
        Thread.ofVirtual().name("txadmin-socket-$logName").start { loop() }
    }

    /** Ends the connection; the pending long-poll request returns right away. */
    fun close() {
        if (!running) return
        running = false
        try { post("1") } catch (_: Exception) { }
    }

    /** Sends a Socket.io event to txAdmin, e.g. `consoleCommand`. */
    fun emit(event: String, arg: Any) {
        if (!running || sid == null) throw TxAdminException(UiMessage("txadmin.client.no-live"), "No live connection to txAdmin.")
        post("42" + mapper.writeValueAsString(listOf(event, arg)))
    }

    private fun loop() {
        var reason = "connection ended"
        try {
            handshake()
            post(CONNECT_NAMESPACE)
            while (running) {
                for (packet in splitPayload(get(pollTimeout))) {
                    handlePacket(packet)?.let { reason = it; running = false }
                    if (!running) break
                }
            }
        } catch (e: Exception) {
            if (running) {
                reason = e.message ?: e.javaClass.simpleName
                logger.debug("txAdmin socket {} closed: {}", logName, reason)
            }
        } finally {
            running = false
            sid = null
            listener.onClosed(reason)
        }
    }

    /** Reads `sid` and the ping timings from the open packet (`0{sid,pingInterval,…}`). */
    private fun handshake() {
        val open = splitPayload(get(HANDSHAKE_TIMEOUT)).firstOrNull { it.startsWith("0") }
            ?: throw IllegalStateException("txAdmin did not answer the Socket.io handshake")
        val handshake = mapper.readTree(open.substring(1))
        sid = handshake.path("sid").asText().ifBlank { null }
            ?: throw IllegalStateException("Socket.io handshake without sid")
        val pingInterval = handshake.path("pingInterval").asLong(DEFAULT_PING_INTERVAL_MS)
        val pingTimeout = handshake.path("pingTimeout").asLong(DEFAULT_PING_TIMEOUT_MS)
        // The server holds a poll open at most until the next ping.
        pollTimeout = Duration.ofMillis(pingInterval + pingTimeout + POLL_GRACE_MS)
    }

    /** Handles one Engine.IO packet. A non-null result means the connection is closed, with this reason. */
    private fun handlePacket(packet: String): String? {
        if (packet.isEmpty()) return null
        when (packet[0]) {
            '2' -> post("3")                 // Ping → Pong
            '6' -> Unit                      // Noop
            '1' -> return "txAdmin closed the connection"
            '4' -> return handleSocketIo(packet.substring(1))
        }
        return null
    }

    private fun handleSocketIo(message: String): String? {
        if (message.isEmpty()) return null
        when (message[0]) {
            '0' -> listener.onConnected()
            '1' -> return "txAdmin disconnected"
            '4' -> return "txAdmin refused the connection: ${message.substring(1)}"
            '2' -> {
                // `2[...]`; an ack ID may precede it, which is not needed.
                val start = message.indexOf('[')
                if (start < 0) return null
                val arr = mapper.readTree(message.substring(start))
                if (!arr.isArray || arr.isEmpty) return null
                listener.onEvent(arr[0].asText(), arr.get(1))
            }
        }
        return null
    }

    private fun url(): String {
        val sb = StringBuilder("$baseUrl/socket.io/?EIO=4&transport=polling")
        sb.append("&rooms=").append(URLEncoder.encode(rooms.joinToString(","), StandardCharsets.UTF_8))
        sid?.let { sb.append("&sid=").append(it) }
        sb.append("&t=").append(ThreadLocalRandom.current().nextLong(1_000_000_000L).toString(36))
        return sb.toString()
    }

    private fun get(timeout: Duration): String {
        val request = HttpRequest.newBuilder(URI.create(url()))
            .timeout(timeout)
            .header("Cookie", cookie)
            .GET()
            .build()
        return send(request)
    }

    private fun post(body: String) {
        synchronized(postLock) {
            val request = HttpRequest.newBuilder(URI.create(url()))
                .timeout(POST_TIMEOUT)
                .header("Cookie", cookie)
                .header("Content-Type", "text/plain;charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build()
            send(request)
        }
    }

    private fun send(request: HttpRequest): String {
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) {
            throw IllegalStateException("Socket.io HTTP ${response.statusCode()}: ${response.body().take(ERROR_BODY_MAX_CHARS)}")
        }
        return response.body()
    }

    private fun splitPayload(payload: String): List<String> = payload.split(RECORD_SEPARATOR)

    private companion object {
        const val RECORD_SEPARATOR = '\u001e'
        /** Engine.IO `4` (message) + Socket.io `0` (connect namespace). */
        const val CONNECT_NAMESPACE = "40"
        const val DEFAULT_PING_INTERVAL_MS = 25_000L
        const val DEFAULT_PING_TIMEOUT_MS = 20_000L
        const val POLL_GRACE_MS = 5_000L
        const val ERROR_BODY_MAX_CHARS = 200
        val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(5)
        val HANDSHAKE_TIMEOUT: Duration = Duration.ofSeconds(15)
        val POST_TIMEOUT: Duration = Duration.ofSeconds(10)
    }
}
