package de.topicelite.admin_panel.services.livemap

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.models.LiveMapPlayerView
import de.topicelite.admin_panel.utils.SseClients
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

@BelongsToModule("livemap")
@Service
class LiveMapSseService(
    private val liveMapPositionService: LiveMapPositionService,
    private val liveMapEnrichmentService: LiveMapEnrichmentService,
) {

    private val logger = LoggerFactory.getLogger(LiveMapSseService::class.java)
    private val clients = SseClients(
        onTimeout = { logger.debug("[LiveMap-SSE] Timeout") },
        onError = { ex -> logger.debug("[LiveMap-SSE] Connection error: {}", ex.toString()) },
    )

    /** Registers a client and sends it the current enriched snapshot right away. */
    fun subscribe(): SseEmitter {
        val emitter = clients.register()

        try {
            val snapshot = liveMapEnrichmentService.enrich(liveMapPositionService.getAll())
            emitter.send(SseEmitter.event().name("livemap-snapshot").data(snapshot))
        } catch (e: Exception) {
            logger.warn("[LiveMap-SSE] Initial snapshot send failed: {}", e.toString(), e)
            clients.remove(emitter)
        }

        logger.debug("[LiveMap-SSE] Client connected, {} active connections", clients.size)
        return emitter
    }

    /** Called after every position batch from FiveM. */
    fun broadcast(positions: Collection<LiveMapPlayerView>) {
        if (clients.isEmpty()) return
        val dead = clients.sendToAll { SseEmitter.event().name("livemap-update").data(positions) }
        if (dead > 0) logger.debug("[LiveMap-SSE] {} dead connections removed, {} active", dead, clients.size)
    }

    @Scheduled(fixedDelay = SseClients.KEEPALIVE_INTERVAL_MS)
    fun sendKeepalive() = clients.keepalive()
}
