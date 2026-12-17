package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserAbsence
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.AbsenceEventDto
import de.topicelite.admin_panel.repositories.WebUserAbsenceRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Input refused (end before start, someone else's or unknown entry); the calendar shows [userMessage] translated. */
class AbsenceRejected(val userMessage: UiMessage) : IllegalArgumentException(userMessage.key)

@Service
@Transactional
class WebUserAbsenceService(
    private val webUserAbsenceRepository: WebUserAbsenceRepository,
) {
    /**
     * All absences of all users overlapping [from, to] (days of the system time zone). Stored in UTC,
     * hence the day bounds are converted.
     */
    fun getAbsencesInRange(from: LocalDate, to: LocalDate): List<WebUserAbsence> {
        return webUserAbsenceRepository.findByStartAtLessThanEqualAndEndAtGreaterThanEqual(
            SystemTime.startOfDayUtc(to.plusDays(1)).minusNanos(1),
            SystemTime.startOfDayUtc(from),
        )
    }

    /**
     * FullCalendar events for [from, to]. Mapped deliberately **here** inside the transaction: with
     * `open-in-view=false`, `webUser.user.username` would otherwise load lazily outside the session
     * → `LazyInitializationException`. `own` marks the user's own entries.
     *
     * Only **active** web users, otherwise placeholder or former accounts show up in the calendar that
     * the support overview filters out (`getAllActive()` predicate).
     */
    fun getAbsenceEvents(from: LocalDate, to: LocalDate, currentUserId: Long?): List<AbsenceEventDto> {
        return getAbsencesInRange(from, to).filter { it.webUser.webUserActive }.map { absence ->
            AbsenceEventDto(
                id = absence.id ?: 0L,
                title = absence.webUser.user.username,
                // Wall clock of the system zone without offset: the calendar shows it as it was entered
                start = SystemTime.toLocal(absence.startAt).toString(),
                end = SystemTime.toLocal(absence.endAt).toString(),
                allDay = absence.allDay,
                reason = absence.reason,
                own = absence.webUser.id == currentUserId,
            )
        }
    }

    /**
     * Date → reason for **one** user in [from, to], for the day dots of the support overview.
     * A multi-day entry marks every day it covers.
     */
    fun getAbsenceMap(webUser: WebUser, from: LocalDate, to: LocalDate): Map<String, String?> {
        val absences = getAbsencesInRange(from, to).filter { it.webUser.id == webUser.id }
        return expandToDays(absences, from, to)
    }

    /**
     * Like [getAbsenceMap], but for **all** users in **one** query; for list pages that would otherwise
     * look up each team member (N+1).
     */
    fun getAbsenceMapsGrouped(from: LocalDate, to: LocalDate): Map<Long, Map<String, String?>> =
        getAbsencesInRange(from, to)
            .groupBy { it.webUser.id ?: -1L }
            .mapValues { (_, absences) -> expandToDays(absences, from, to) }

    /** Expands periods to single days: date → reason (null = present). */
    private fun expandToDays(absences: List<WebUserAbsence>, from: LocalDate, to: LocalDate): Map<String, String?> {
        val result = LinkedHashMap<String, String?>()
        from.datesUntil(to.plusDays(1)).forEach { result[it.toString()] = null }

        absences.forEach { absence ->
            val firstDay = maxOf(from, SystemTime.dateOf(absence.startAt))
            val lastDay = minOf(to, SystemTime.dateOf(absence.endAt))
            var day = firstDay
            while (!day.isAfter(lastDay)) {
                // The first absence of the day wins.
                if (result[day.toString()] == null) result[day.toString()] = absence.reason
                day = day.plusDays(1)
            }
        }
        return result
    }

    fun create(webUser: WebUser, startAt: LocalDateTime, endAt: LocalDateTime, allDay: Boolean, reason: String): WebUserAbsence {
        val (start, end) = normalize(startAt, endAt, allDay)
        if (end.isBefore(start)) throw AbsenceRejected(UiMessage("profile.absence.error.end-before-start"))
        return webUserAbsenceRepository.save(
            WebUserAbsence(webUser = webUser, startAt = start, endAt = end, allDay = allDay, reason = reason)
        )
    }

    fun update(id: Long, webUser: WebUser, startAt: LocalDateTime, endAt: LocalDateTime, allDay: Boolean, reason: String) {
        val absence = webUserAbsenceRepository.findById(id).orElseThrow {
            AbsenceRejected(UiMessage("profile.absence.error.not-found"))
        }
        if (absence.webUser.id != webUser.id) throw AbsenceRejected(UiMessage("profile.absence.error.not-own-edit"))
        val (start, end) = normalize(startAt, endAt, allDay)
        if (end.isBefore(start)) throw AbsenceRejected(UiMessage("profile.absence.error.end-before-start"))
        absence.startAt = start
        absence.endAt = end
        absence.allDay = allDay
        absence.reason = reason
        webUserAbsenceRepository.save(absence)
    }

    /**
     * Returns the deleted entry so the UI can offer an undo. The row is really gone (no soft delete);
     * restoring creates a new entry with the same values via [create].
     */
    fun delete(id: Long, webUser: WebUser): WebUserAbsence? {
        val absence = webUserAbsenceRepository.findById(id).orElse(null) ?: return null
        if (absence.webUser.id != webUser.id) throw AbsenceRejected(UiMessage("profile.absence.error.not-own-delete"))
        webUserAbsenceRepository.delete(absence)
        return absence
    }

    /**
     * [startAt]/[endAt] are wall clock of the system zone (calendar input). For all-day entries the times are
     * moved to start/end of day, whatever the frontend sends, then converted to UTC.
     */
    private fun normalize(startAt: LocalDateTime, endAt: LocalDateTime, allDay: Boolean): Pair<LocalDateTime, LocalDateTime> {
        val (start, end) = if (allDay) {
            startAt.toLocalDate().atStartOfDay() to endAt.toLocalDate().atTime(LocalTime.of(23, 59, 59))
        } else {
            startAt to endAt
        }
        return SystemTime.toUtc(start) to SystemTime.toUtc(end)
    }
}
