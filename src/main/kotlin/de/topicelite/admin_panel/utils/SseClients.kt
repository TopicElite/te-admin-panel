package de.topicelite.admin_panel.utils

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The open SSE connections of one stream; a client whose send fails is dropped. Used by the dashboard, activity,
 * live map and deploy streams
 *
 * @param timeoutMs after this the connection ends and the browser reconnects by itself
 * @param onTimeout / [onError] run before the client is dropped (for logging)
 */
class SseClients(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val onTimeout: () -> Unit = {},
    private val onError: (Throwable) -> Unit = {},
) {
    private val emitters = CopyOnWriteArrayList<SseEmitter>()

    val size: Int get() = emitters.size

    fun isEmpty(): Boolean = emitters.isEmpty()

    /** A new client; it is in the list before anything is sent to it. */
    fun register(): SseEmitter {
        val emitter = SseEmitter(timeoutMs)
        emitters.add(emitter)
        emitter.onCompletion { emitters.remove(emitter) }
        emitter.onTimeout { onTimeout(); emitters.remove(emitter) }
        emitter.onError { ex -> onError(ex); emitters.remove(emitter) }
        return emitter
    }

    fun remove(emitter: SseEmitter) {
        emitters.remove(emitter)
    }

    /**
     * Sends to every client and returns how many dead connections were removed. [event] builds one event per
     * client: `SseEventBuilder.build()` appends to its text, so one builder must not be sent twice.
     */
    fun sendToAll(event: () -> SseEmitter.SseEventBuilder): Int {
        val dead = emitters.filter { emitter ->
            try {
                emitter.send(event())
                false
            } catch (e: Exception) {
                true
            }
        }
        if (dead.isNotEmpty()) emitters.removeAll(dead.toSet())
        return dead.size
    }

    /** A comment keeps the connection open so that a reverse proxy does not cut it. */
    fun keepalive() {
        if (emitters.isEmpty()) return
        sendToAll { SseEmitter.event().comment("keepalive") }
    }

    /** Ends every connection; [onFailure] for a client that was already closed. */
    fun completeAll(onFailure: (Exception) -> Unit = {}) {
        emitters.forEach { emitter ->
            try {
                emitter.complete()
            } catch (e: Exception) {
                onFailure(e)
            }
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 300_000L

        /** Below the idle timeout of a reverse proxy. */
        const val KEEPALIVE_INTERVAL_MS = 25_000L
    }
}
