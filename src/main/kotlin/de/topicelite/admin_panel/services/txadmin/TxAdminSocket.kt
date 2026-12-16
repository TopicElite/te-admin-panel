package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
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
 * Minimaler Socket.io-Client (Engine.IO v4, **nur Long-Polling**) für die Live-Daten von txAdmin —
 * ein WebSocket-Upgrade kommt bei txAdmin nie an.
 *
 * Die Räume (`rooms=status,liveconsole,…`) und das Session-Cookie gehören in den **Handshake** —
 * txAdmin wertet `socket.handshake.query` und `.headers.cookie` aus, nichts danach.
 *
 * ⚠️ POSTs dürfen sich nicht überlappen: Engine.IO schließt die Verbindung bei „data request
 * overlap". Pong (Lese-Thread) und [emit] (Request-Thread) laufen deshalb über [postLock].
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

    /** Verbindung beenden — die laufende Long-Poll-Anfrage kehrt danach sofort zurück. */
    fun close() {
        if (!running) return
        running = false
        try { post("1") } catch (_: Exception) { }
    }

    /** Socket.io-Ereignis an txAdmin senden, z. B. `consoleCommand`. */
    fun emit(event: String, arg: Any) {
        if (!running || sid == null) throw IllegalStateException("Keine Live-Verbindung zu txAdmin.")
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

    /** Liest `sid` und Ping-Zeiten aus dem Open-Paket (`0{sid,pingInterval,…}`). */
    private fun handshake() {
        val open = splitPayload(get(HANDSHAKE_TIMEOUT)).firstOrNull { it.startsWith("0") }
            ?: throw IllegalStateException("txAdmin did not answer the Socket.io handshake")
        val handshake = mapper.readTree(open.substring(1))
        sid = handshake.path("sid").asText().ifBlank { null }
            ?: throw IllegalStateException("Socket.io handshake without sid")
        val pingInterval = handshake.path("pingInterval").asLong(DEFAULT_PING_INTERVAL_MS)
        val pingTimeout = handshake.path("pingTimeout").asLong(DEFAULT_PING_TIMEOUT_MS)
        // Der Server hält einen Poll höchstens bis zum nächsten Ping offen.
        pollTimeout = Duration.ofMillis(pingInterval + pingTimeout + POLL_GRACE_MS)
    }

    /** Verarbeitet ein Engine.IO-Paket. Rückgabe ≠ null = Verbindung ist zu, mit diesem Grund. */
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
                // `2[...]` — davor könnte noch eine Ack-ID stehen, die wir nicht brauchen.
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
        /** Engine.IO `4` (Nachricht) + Socket.io `0` (Namespace verbinden). */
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
