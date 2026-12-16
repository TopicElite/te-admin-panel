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

/** Eingabe abgelehnt (Ende vor Start, fremder oder unbekannter Eintrag); [userMessage] zeigt der Kalender übersetzt an. */
class AbsenceRejected(val userMessage: UiMessage) : IllegalArgumentException(userMessage.key)

@Service
@Transactional
class WebUserAbsenceService(
    private val webUserAbsenceRepository: WebUserAbsenceRepository,
) {
    /**
     * Alle Abwesenheiten, die den Bereich [from, to] (Tage der Systemzeitzone) schneiden — über alle User.
     * Gespeichert wird UTC (`docs/development.md#times`), die Tagesgrenzen werden deshalb umgerechnet.
     */
    fun getAbsencesInRange(from: LocalDate, to: LocalDate): List<WebUserAbsence> {
        return webUserAbsenceRepository.findByStartAtLessThanEqualAndEndAtGreaterThanEqual(
            SystemTime.startOfDayUtc(to.plusDays(1)).minusNanos(1),
            SystemTime.startOfDayUtc(from),
        )
    }

    /**
     * FullCalendar-Events für [from, to] — Mapping bewusst **hier** (innerhalb der Transaktion), da
     * `open-in-view=false` ist und `webUser.user.username` sonst außerhalb der Session lazy nachlädt
     * → `LazyInitializationException`. `own` markiert eigene Einträge.
     *
     * Nur **aktive** WebUser: sonst tauchen Platzhalter-/Ex-Konten (z. B. „Anonymous") im Kalender
     * auf, die in der Support-Übersicht bewusst gefiltert sind (`getAllActive()`-Prädikat).
     */
    fun getAbsenceEvents(from: LocalDate, to: LocalDate, currentUserId: Long?): List<AbsenceEventDto> {
        return getAbsencesInRange(from, to).filter { it.webUser.webUserActive }.map { absence ->
            AbsenceEventDto(
                id = absence.id ?: 0L,
                title = absence.webUser.user.username,
                // Wanduhr der Systemzeitzone ohne Offset: der Kalender zeigt sie so, wie sie eingegeben wurde
                start = SystemTime.toLocal(absence.startAt).toString(),
                end = SystemTime.toLocal(absence.endAt).toString(),
                allDay = absence.allDay,
                reason = absence.reason,
                own = absence.webUser.id == currentUserId,
            )
        }
    }

    /**
     * Datum → Grund für **einen** User im Fenster [from, to], für die Tages-Punkte der Support-Übersicht.
     * Ein mehrtägiger Eintrag leuchtet an jedem betroffenen Tag.
     */
    fun getAbsenceMap(webUser: WebUser, from: LocalDate, to: LocalDate): Map<String, String?> {
        val absences = getAbsencesInRange(from, to).filter { it.webUser.id == webUser.id }
        return expandToDays(absences, from, to)
    }

    /**
     * Wie [getAbsenceMap], aber für **alle** User in **einer** Query — für Listen-Seiten, die sonst
     * pro Teammitglied einzeln nachschlagen würden (N+1 über den gesamten Team-Bestand).
     */
    fun getAbsenceMapsGrouped(from: LocalDate, to: LocalDate): Map<Long, Map<String, String?>> =
        getAbsencesInRange(from, to)
            .groupBy { it.webUser.id ?: -1L }
            .mapValues { (_, absences) -> expandToDays(absences, from, to) }

    /** Zeiträume auf Einzeltage auflösen: Datum → Grund (null = anwesend). */
    private fun expandToDays(absences: List<WebUserAbsence>, from: LocalDate, to: LocalDate): Map<String, String?> {
        val result = LinkedHashMap<String, String?>()
        from.datesUntil(to.plusDays(1)).forEach { result[it.toString()] = null }

        absences.forEach { absence ->
            val firstDay = maxOf(from, SystemTime.dateOf(absence.startAt))
            val lastDay = minOf(to, SystemTime.dateOf(absence.endAt))
            var day = firstDay
            while (!day.isAfter(lastDay)) {
                // Erste Abwesenheit des Tages gewinnt; nur überschreiben wenn noch leer.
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
     * Gibt den gelöschten Eintrag zurück, damit die Oberfläche ein „Rückgängig" anbieten kann.
     * Die Zeile ist danach wirklich weg (kein Soft-Delete) — das Wiederherstellen legt über
     * [create] einen neuen Eintrag mit denselben Werten an.
     */
    fun delete(id: Long, webUser: WebUser): WebUserAbsence? {
        val absence = webUserAbsenceRepository.findById(id).orElse(null) ?: return null
        if (absence.webUser.id != webUser.id) throw AbsenceRejected(UiMessage("profile.absence.error.not-own-delete"))
        webUserAbsenceRepository.delete(absence)
        return absence
    }

    /**
     * [startAt]/[endAt] sind Wanduhr der Systemzeitzone (Eingabe im Kalender). Bei „Ganztägig" die Uhrzeiten auf
     * Tagesanfang/-ende ziehen — egal was das Frontend schickt —, dann nach UTC umrechnen.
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
