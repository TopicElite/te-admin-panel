package de.topicelite.admin_panel.services.deploy

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.utils.SseClients
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

private data class BufferedEvent(val event: String, val data: String)

/**
 * SSE-Fortschritt je Deploy-Anfrage.
 *
 * Gesendete Events werden je Anfrage gepuffert: ein schneller Transfer (etwa `DELETE_ONLY`) kann fertig
 * sein, bevor der Browser verbunden ist, und ohne Puffer hinge die Anzeige bis zum Neuladen. Ein neuer
 * Emitter bekommt deshalb zuerst alles nachgeliefert. `percent` kommt bei großen Dateien sehr oft und wird
 * nicht gepuffert, aufgehoben wird nur der letzte Stand.
 */
@BelongsToModule("deploy")
@Service
class DeployTransferSseService {

    private val logger = LoggerFactory.getLogger(DeployTransferSseService::class.java)
    private val clients = ConcurrentHashMap<Long, SseClients>()
    private val eventBuffer = ConcurrentHashMap<Long, CopyOnWriteArrayList<BufferedEvent>>()
    private val latestPercent = ConcurrentHashMap<Long, String>()

    private companion object {
        const val EMITTER_TIMEOUT_MS = 30 * 60 * 1000L
        /** So lange bleibt der Puffer nach „done“, für einen Browser, der erst danach verbindet. */
        const val BUFFER_GRACE_MS = 30_000L
    }

    /**
     * [running] = laut DB läuft gerade ein Transfer/Rollback. Wenn nicht und auch kein Puffer mehr
     * vorliegt (Browser verbindet nach dem Ende neu), kommt sofort `done: STALE`, statt ewig zu warten.
     */
    fun subscribe(requestId: Long, running: Boolean): SseEmitter {
        val list = clients.computeIfAbsent(requestId) { SseClients(EMITTER_TIMEOUT_MS) }
        val emitter = list.register()

        eventBuffer[requestId]?.forEach { buffered ->
            sendOrDrop(emitter, list) { it.send(SseEmitter.event().name(buffered.event).data(buffered.data)) }
        }
        latestPercent[requestId]?.let { percent ->
            sendOrDrop(emitter, list) { it.send(SseEmitter.event().name("percent").data(percent)) }
        }
        if (!running && eventBuffer[requestId].isNullOrEmpty()) {
            sendOrDrop(emitter, list) {
                it.send(SseEmitter.event().name("done").data("STALE"))
                it.complete()
            }
        }
        return emitter
    }

    private fun sendOrDrop(emitter: SseEmitter, list: SseClients, action: (SseEmitter) -> Unit) {
        try {
            action(emitter)
        } catch (e: Exception) {
            list.remove(emitter)
        }
    }

    /** Zu Beginn eines neuen Transfer-Versuchs, damit kein alter Puffer nachgeliefert wird. */
    fun reset(requestId: Long) {
        eventBuffer.remove(requestId)
        latestPercent.remove(requestId)
    }

    /** Fortschritt in Prozent; nur der letzte Stand wird aufgehoben. */
    fun emitPercent(requestId: Long, data: String) {
        latestPercent[requestId] = data
        send(requestId, "percent", data)
    }

    fun emit(requestId: Long, event: String, data: String) {
        eventBuffer.computeIfAbsent(requestId) { CopyOnWriteArrayList() }.add(BufferedEvent(event, data))
        send(requestId, event, data)
    }

    private fun send(requestId: Long, event: String, data: String) {
        val list = clients[requestId] ?: return
        list.sendToAll { SseEmitter.event().name(event).data(data) }
    }

    fun complete(requestId: Long) {
        clients.remove(requestId)?.completeAll {
            logger.debug("Emitter for request {} already closed", requestId)
        }
        Thread {
            Thread.sleep(BUFFER_GRACE_MS)
            eventBuffer.remove(requestId)
            latestPercent.remove(requestId)
        }.start()
    }

    @Scheduled(fixedDelay = SseClients.KEEPALIVE_INTERVAL_MS)
    fun sendKeepalive() {
        clients.values.forEach { it.keepalive() }
    }
}
