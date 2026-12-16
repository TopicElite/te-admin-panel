package de.topicelite.admin_panel.teamlog

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.gameserver.GameServerRepository
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.fivem.FiveMApiEventService
import de.topicelite.admin_panel.settings.OperationsSettings
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * Stores the team actions te_bridge reports (event queue, [FiveMApiEventService.once] against duplicates) and
 * deletes them after the retention. No page shows them yet; the queries below are what such a page needs.
 */
@Service
class TeamActionService(
    private val repository: TeamActionRepository,
    private val userRepository: UserRepository,
    private val webUserRepository: WebUserRepository,
    private val servers: GameServerRepository,
    private val settings: SettingsService,
    private val events: FiveMApiEventService,
) {
    private val logger = LoggerFactory.getLogger(TeamActionService::class.java)

    /** `false` = the eventId was processed before (duplicate from the queue). */
    fun record(report: TeamActionReport, serverKey: String?): Boolean {
        val time = events.eventTime(report.occurredAt)
        return events.once(report.eventId, EVENT_TYPE, time) {
            val server = serverKey?.let(servers::findByKey)
            repository.save(
                TeamActions.toEntity(report, time.timestamp, utcNow(), server?.id, server?.name, ::webUserIdOf),
            )
            true
        } ?: false
    }

    private fun webUserIdOf(discordId: DiscordId): Long? =
        userRepository.findByDiscordIdLong(discordId.value).orElse(null)
            ?.let { user -> webUserRepository.findByUser(user).orElse(null)?.id }

    fun byWebUser(webUserId: Long, limit: Int = DEFAULT_LIMIT): List<TeamAction> =
        repository.findByWebUserIdOrderByOccurredAtDescIdDesc(webUserId, page(limit))

    fun byActorDiscordId(discordId: Long, limit: Int = DEFAULT_LIMIT): List<TeamAction> =
        repository.findByActorDiscordIdOrderByOccurredAtDescIdDesc(discordId, page(limit))

    fun byActorCharacter(characterId: String, limit: Int = DEFAULT_LIMIT): List<TeamAction> =
        repository.findByActorCharacterIdOrderByOccurredAtDescIdDesc(characterId, page(limit))

    fun onCharacter(characterId: String, limit: Int = DEFAULT_LIMIT): List<TeamAction> =
        repository.findByTargetCharacterIdOrderByOccurredAtDescIdDesc(characterId, page(limit))

    private fun page(limit: Int) = PageRequest.of(0, limit.coerceIn(1, MAX_LIMIT))

    /**
     * 03:50 in the system time zone, after the event cleanup (03:35). Runs while the module is off as well: a
     * retention is a promise about how long data stays, not work of the module.
     */
    @BelongsToModule("ic-menu", runsWhenOff = true)
    @Scheduled(cron = "0 50 3 * * *")
    @Transactional
    fun cleanup() {
        try {
            val days = settings.get(OperationsSettings.TEAM_ACTION_RETENTION_DAYS).toLong()
            val deleted = deleteOlderThan(utcNow().minusDays(days))
            if (deleted > 0) logger.info("[Team actions] deleted {} entries older than {} days", deleted, days)
        } catch (e: Exception) {
            logger.warn("[Team actions] cleanup failed: {}", e.message)
        }
    }

    @Transactional
    fun deleteOlderThan(before: LocalDateTime): Int = repository.deleteOccurredBefore(before)

    companion object {
        const val EVENT_TYPE = "TEAM_ACTION"
        const val DEFAULT_LIMIT = 100
        const val MAX_LIMIT = 1000
    }
}
