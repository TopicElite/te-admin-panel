package de.topicelite.admin_panel.services.dashboard

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.utils.SseClients
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

/** Die Online-Spielerzahl live auf dem Dashboard. */
@BelongsToModule("dashboard")
@Service
class DashboardSseService(
    private val fiveMUserService: FiveMUserService
) {

    private val logger = LoggerFactory.getLogger(DashboardSseService::class.java)
    private val clients = SseClients()

    /** Der neue Client bekommt sofort die aktuelle Zahl. */
    fun subscribe(): SseEmitter {
        val emitter = clients.register()
        try {
            emitter.send(onlineCountEvent(fiveMUserService.countAllOnlineFiveMUsers()))
        } catch (e: Exception) {
            clients.remove(emitter)
        }

        logger.debug("[SSE] Client connected, {} active connections", clients.size)
        return emitter
    }

    /** Nach `player/join`, `player/drop` und `player/list`. */
    fun broadcastOnlineCount() {
        if (clients.isEmpty()) return

        val count = fiveMUserService.countAllOnlineFiveMUsers()
        val removed = clients.sendToAll { onlineCountEvent(count) }
        if (removed > 0) {
            logger.debug("[SSE] removed {} dead connections, {} active", removed, clients.size)
        }
    }

    @Scheduled(fixedDelay = SseClients.KEEPALIVE_INTERVAL_MS)
    fun sendKeepalive() = clients.keepalive()

    private fun onlineCountEvent(count: Any): SseEmitter.SseEventBuilder =
        SseEmitter.event().name("online-count").data(count)
}
