package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.entities.SupportDayAvailability
import de.topicelite.admin_panel.entities.SupportWeeklyRecord
import de.topicelite.admin_panel.time.SystemTime
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Week boundaries of the support activity: Monday 00:00 in the system time zone as a UTC value.
 * ⚠️ Always calculate via days, never `plusWeeks` on the UTC value (DST would shift it by an hour).
 */
internal object SupportWeeks {

    const val DAYS = 7L

    fun start(monday: LocalDate): LocalDateTime = SystemTime.startOfDayUtc(monday)

    fun end(monday: LocalDate): LocalDateTime = SystemTime.startOfDayUtc(monday.plusDays(DAYS))

    /** The seven days of a new week record, all available. */
    fun availableDays(record: SupportWeeklyRecord, monday: LocalDate): List<SupportDayAvailability> =
        (0 until DAYS).map { SupportDayAvailability(weeklyRecord = record, date = monday.plusDays(it)) }
}
