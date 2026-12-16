package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.entities.SupportDayAvailability
import de.topicelite.admin_panel.entities.SupportWeeklyRecord
import de.topicelite.admin_panel.time.SystemTime
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Wochengrenzen der Support-Aktivität: Montag 00:00 der Systemzeitzone als UTC-Wert. ⚠️ Immer über
 * die Tage rechnen, nie `plusWeeks` auf dem UTC-Wert (Sommerzeit verschöbe um eine Stunde).
 */
internal object SupportWeeks {

    const val DAYS = 7L

    fun start(monday: LocalDate): LocalDateTime = SystemTime.startOfDayUtc(monday)

    fun end(monday: LocalDate): LocalDateTime = SystemTime.startOfDayUtc(monday.plusDays(DAYS))

    /** Die sieben Tage eines neuen Wochen-Records, alle verfügbar. */
    fun availableDays(record: SupportWeeklyRecord, monday: LocalDate): List<SupportDayAvailability> =
        (0 until DAYS).map { SupportDayAvailability(weeklyRecord = record, date = monday.plusDays(it)) }
}
