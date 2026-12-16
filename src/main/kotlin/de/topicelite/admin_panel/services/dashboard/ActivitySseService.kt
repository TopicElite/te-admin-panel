package de.topicelite.admin_panel.services.dashboard

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.models.ActivityFiveMItem
import de.topicelite.admin_panel.utils.SseClients
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionalEventListener
import org.springframework.transaction.event.TransactionPhase
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

/** FiveM-Aktivitäten live auf der Activity-Seite. */
@BelongsToModule("characters")
@Service
class ActivitySseService {

    private val logger = LoggerFactory.getLogger(ActivitySseService::class.java)
    private val clients = SseClients()

    /** Ohne ersten Versand: die Seite ist schon serverseitig gerendert. */
    fun subscribe(): SseEmitter {
        val emitter = clients.register()
        logger.debug("[SSE Activity] Client connected, {} active connections", clients.size)
        return emitter
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    fun onActivity(item: ActivityFiveMItem) {
        if (clients.isEmpty()) return

        val payload = payloadOf(item)
        val removed = clients.sendToAll {
            SseEmitter.event().name("activity").data(payload, MediaType.APPLICATION_JSON)
        }
        if (removed > 0) {
            logger.debug("[SSE Activity] removed {} dead connections, {} active", removed, clients.size)
        }
    }

    @Scheduled(fixedDelay = SseClients.KEEPALIVE_INTERVAL_MS)
    fun sendKeepalive() = clients.keepalive()

    private fun payloadOf(item: ActivityFiveMItem): Map<String, Any?> = mapOf(
        "type" to item.type.name,
        // Wall clock of the system zone; the script prints it in the pattern of the reader's language
        "timeStamp" to SystemTime.format(item.timeStamp, "yyyy-MM-dd'T'HH:mm"),
        "playerId" to item.playerId,
        "playerName" to item.playerName,
        "affectedUserDiscordId" to item.affectedUserDiscordId?.toString(),
        "affectedUserName" to item.affectedUserName,
        "message" to item.message
    )
}
