package de.topicelite.admin_panel.services.login

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import org.slf4j.LoggerFactory
import org.springframework.session.FindByIndexNameSessionRepository
import org.springframework.session.Session
import org.springframework.stereotype.Service

@Service
class SessionKillService(
    private val sessionRepository: FindByIndexNameSessionRepository<out Session>
) {
    private val logger = LoggerFactory.getLogger(SessionKillService::class.java)

    fun killSessions(discordId: DiscordId) {
        val sessionIds = sessionRepository.findByPrincipalName(discordId.value.toString()).keys
        if (sessionIds.isEmpty()) return
        sessionIds.forEach { sessionId -> sessionRepository.deleteById(sessionId) }
        logger.info("Sessions ended for discordId={} ({} sessions terminated)", discordId.value, sessionIds.size)
    }
}
