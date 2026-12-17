package de.topicelite.admin_panel.models

import de.topicelite.admin_panel.entities.WebUser
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * One row of the support activity overview, the same for week and month mode since both use the same
 * period calculations.
 *
 * `availabilityMap`/`absenceMap` are filled only in week mode (day dots Mon–Sun), `absenceDayCount`
 * only in month mode (a number instead of 28–31 columns).
 */
data class SupportActivityOverviewRow(
    val webUser: WebUser,
    val icHours: Double,
    val voiceSupportCount: Int,
    /** Average stars of the voice supports in the period; `null` = no rating (or no right to see it). */
    val ratingAverage: Double?,
    val ratingCount: Int,
    val ticketMessageCount: Int,
    /** false = approximated from weekly values (period before TicketMessageDailyCount); the UI shows `~` */
    val ticketMessagesExact: Boolean,
    /** Immigration duty (immigration script, reported via te_bridge). */
    val immigrationDutySeconds: Long,
    val immigrationDutyCount: Int,
    /** Duty mode of te_staff (admin menu), separate from immigration duty. */
    val staffDutySeconds: Long,
    val staffDutyCount: Int,
    val immigrationCount: Int,
    val lastConnection: LocalDateTime?,
    /** Preformatted (month mode: several week blocks); empty = no remark. */
    val remarkText: String,
    val availabilityMap: Map<LocalDate, Boolean>,
    val absenceMap: Map<String, String?>,
    val absenceDayCount: Int,
)
