package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.StaffDutySession
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.StaffDutySessionRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Times in the te_staff **duty mode**. Immigration duty (immigration script via te_bridge) is separate
 * and lives in [ImmigrationService].
 */
@Service
@Transactional
class StaffDutyService(
    private val staffDutySessionRepository: StaffDutySessionRepository,
    private val userRepository: UserRepository,
    private val webUserRepository: WebUserRepository,
) {

    /**
     * [at] = real time from FiveM (`occurredAt`, in the past when delivered late). The te_bridge queue
     * delivers strictly in order, so an open session is never newer than [at]; `maxOf` only guards
     * against clock skew.
     */
    fun dutyStart(discordId: DiscordId, at: LocalDateTime = utcNow()) {
        val webUser = findWebUser(discordId) ?: return
        staffDutySessionRepository.findByWebUserAndEndedAtIsNull(webUser).ifPresent {
            it.endedAt = maxOf(at, it.startedAt)
            staffDutySessionRepository.save(it)
        }
        staffDutySessionRepository.save(StaffDutySession(webUser = webUser, startedAt = at))
    }

    fun dutyEnd(discordId: DiscordId, at: LocalDateTime = utcNow()) {
        val webUser = findWebUser(discordId) ?: return
        staffDutySessionRepository.findByWebUserAndEndedAtIsNull(webUser).ifPresent {
            it.endedAt = maxOf(at, it.startedAt)
            staffDutySessionRepository.save(it)
        }
    }

    /**
     * Syncs with the **complete** duty mode list (te_staff sends it periodically and after resource
     * start): closes missing sessions, opens new ones. Catches what the single events miss (te_staff
     * restart without sign-off, lost requests, weekly rollover). Counterpart of `ImmigrationService.syncDuty`.
     *
     * [at] = time of the list in FiveM. The list goes through the same queue as `dutyStart`/`dutyEnd`;
     * using "now" instead would close sessions at the wrong time when the list arrives late.
     */
    fun syncDuty(discordIds: Collection<DiscordId>, at: LocalDateTime = utcNow()) {
        val onDuty = discordIds.toSet().mapNotNull { findWebUser(it) }.associateBy { it.id }
        val open = staffDutySessionRepository.findByEndedAtIsNull()
        open.filter { it.webUser.id !in onDuty.keys }.forEach {
            it.endedAt = maxOf(at, it.startedAt)
            staffDutySessionRepository.save(it)
        }
        val alreadyOpen = open.map { it.webUser.id }.toSet()
        onDuty.values.filter { it.id !in alreadyOpen }.forEach {
            staffDutySessionRepository.save(StaffDutySession(webUser = it, startedAt = at))
        }
    }

    /** Who is in duty mode right now (open sessions), for the dashboard live card. */
    fun getOnDutyStaff(): List<WebUser> = staffDutySessionRepository.findByEndedAtIsNull().map { it.webUser }

    fun closeAllOpenSessions(closedAt: LocalDateTime) {
        staffDutySessionRepository.findByEndedAtIsNull().forEach {
            it.endedAt = closedAt
            staffDutySessionRepository.save(it)
        }
    }

    fun getTotalDutySeconds(webUser: WebUser, from: LocalDateTime, to: LocalDateTime): Long {
        return staffDutySessionRepository.findByWebUserAndStartedAtBetween(webUser, from, to)
            .filter { it.endedAt != null }
            .sumOf { session -> ChronoUnit.SECONDS.between(session.startedAt, session.endedAt) }
    }

    fun getDutySessionCount(webUser: WebUser, from: LocalDateTime, to: LocalDateTime): Int {
        return staffDutySessionRepository.findByWebUserAndStartedAtBetween(webUser, from, to).size
    }

    private fun findWebUser(discordId: DiscordId): WebUser? {
        val user = userRepository.findByDiscordIdLong(discordId.value).orElse(null) ?: return null
        return webUserRepository.findByUser(user).orElse(null)
    }
}
