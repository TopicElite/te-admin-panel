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
 * Zeiten im **Duty-Modus** von te_staff. Der Einreise-Dienst (Einreise-Skript über te_bridge) ist davon
 * getrennt und liegt in [ImmigrationService].
 */
@Service
@Transactional
class StaffDutyService(
    private val staffDutySessionRepository: StaffDutySessionRepository,
    private val userRepository: UserRepository,
    private val webUserRepository: WebUserRepository,
) {

    /**
     * [at] = echter Zeitpunkt aus FiveM (`occurredAt`, bei Nachlieferung in der Vergangenheit).
     * Die Warteschlange in te_bridge liefert streng in Reihenfolge — eine offene Session ist
     * deshalb nie jünger als [at]; `maxOf` fängt nur den Uhrfehler ab.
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
     * Abgleich mit der **vollständigen** Liste im Duty-Modus (te_staff schickt sie regelmäßig und
     * nach dem Resource-Start): fehlende Sessions schließen, neue öffnen. Fängt ab, was die
     * Einzelmeldungen verpassen -- Neustart von te_staff ohne Abmeldung, verlorene Requests,
     * Wochen-Rollover. Gegenstück zu `ImmigrationService.syncDuty`.
     *
     * [at] = Zeitpunkt der Liste in FiveM. Die Liste läuft durch dieselbe Warteschlange wie
     * `dutyStart`/`dutyEnd`; mit „jetzt" statt [at] schlösse eine nachgelieferte Liste Sessions zur
     * falschen Uhrzeit.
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

    /** Wer gerade im Duty-Modus ist (offene Sessions) -- für die Live-Karte im Dashboard. */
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
