package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.entities.SupportWeeklyRecord
import de.topicelite.admin_panel.models.SupportActivityOverviewRow
import de.topicelite.admin_panel.services.database.ImmigrationService
import de.topicelite.admin_panel.services.database.StaffDutyService
import de.topicelite.admin_panel.services.database.WebUserAbsenceService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.support.SupportActivityService
import de.topicelite.admin_panel.services.support.SupportRatingService
import de.topicelite.admin_panel.services.support.TicketCount
import org.springframework.context.i18n.LocaleContextHolder
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

@Controller
class SupportActivityOverviewController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val webUserService: WebUserService,
    private val supportActivityService: SupportActivityService,
    private val immigrationService: ImmigrationService,
    private val staffDutyService: StaffDutyService,
    private val webUserAbsenceService: WebUserAbsenceService,
    private val supportRatingService: SupportRatingService,
    private val messages: PanelMessages,
) {

    /**
     * Wochen- und Monatsansicht teilen sich denselben Rechenweg — nur der Zeitraum unterscheidet
     * sich. Dadurch gilt immer „Monat = Summe seiner Tage" und beide Ansichten widersprechen sich nie.
     */
    @GetMapping("/activity/support")
    fun overview(
        @RequestParam(required = false) weekStart: String?,
        @RequestParam(required = false) month: String?,
        @RequestParam(required = false, defaultValue = "week") mode: String,
        model: Model,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewSupportActivity) return "redirect:/dashboard?noPermission"
        model.addAttribute("webUser", webUser)

        val monthMode = mode == "month"

        // weekStart = Monday as date of the system time zone (older links: "2026-12-07T00:00")
        val selectedWeekStart = weekStart?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.let(SystemTime::startOfDayUtc)
            ?: supportActivityService.currentWeekStart()
        val selectedMonth = runCatching { YearMonth.parse(month) }
            .getOrElse { YearMonth.from(SystemTime.today()) }

        // Zeitraum [from, to) — exklusives Ende, damit Tage/Wochen/Monate luckenlos aneinandergrenzen.
        // Day boundaries of the system time zone as UTC values (docs/development.md#times).
        val from = if (monthMode) SystemTime.startOfDayUtc(selectedMonth.atDay(1)) else selectedWeekStart
        val to = if (monthMode) SystemTime.startOfDayUtc(selectedMonth.plusMonths(1).atDay(1))
        else supportActivityService.weekEndOf(selectedWeekStart)

        val activeWebUsers = webUserService.getAll().filter { it.webUserActive }

        // Je Kennzahl EINE Sammel-Query fuer alle User (kein N+1 ueber den Team-Bestand).
        val icHoursByUser = supportActivityService.calculateIcHoursGrouped(activeWebUsers, from, to)
        val voiceByUser = supportActivityService.countVoiceSupportGrouped(activeWebUsers, from, to)
        val ticketsByUser = supportActivityService.getTicketMessageCountsGrouped(activeWebUsers, from, to)
        // Bewertungen sind ein eigenes Recht — ohne es wird gar nicht erst geladen.
        val showRatings = webUser.permissions.canViewSupportRatings
        val ratingsByUser = if (showRatings) supportRatingService.getRatingAverageGrouped(activeWebUsers, from, to) else emptyMap()
        val recordsByUser = supportActivityService.getRecordsGroupedByWebUser(from, to)
        val fromDate = SystemTime.dateOf(from)
        val toDate = SystemTime.dateOf(to).minusDays(1)
        val absencesByUser = webUserAbsenceService.getAbsenceMapsGrouped(fromDate, toDate)
        val emptyAbsences: Map<String, String?> =
            fromDate.datesUntil(toDate.plusDays(1)).toList().associate { it.toString() to null }

        val rows = activeWebUsers.map { wu ->
            val webUserId = wu.id ?: -1L
            val records = recordsByUser[webUserId].orEmpty()
            val tickets = ticketsByUser[webUserId] ?: TicketCount(0, true)
            val absenceMap = absencesByUser[webUserId] ?: emptyAbsences

            SupportActivityOverviewRow(
                webUser = wu,
                icHours = icHoursByUser[webUserId] ?: 0.0,
                voiceSupportCount = voiceByUser[webUserId] ?: 0,
                ratingAverage = ratingsByUser[webUserId]?.average,
                ratingCount = ratingsByUser[webUserId]?.count ?: 0,
                ticketMessageCount = tickets.value,
                ticketMessagesExact = tickets.exact,
                immigrationDutySeconds = immigrationService.getTotalDutySeconds(wu, from, to),
                immigrationDutyCount = immigrationService.getDutySessionCount(wu, from, to),
                staffDutySeconds = staffDutyService.getTotalDutySeconds(wu, from, to),
                staffDutyCount = staffDutyService.getDutySessionCount(wu, from, to),
                immigrationCount = immigrationService.getImmigrationCount(wu, from, to),
                lastConnection = supportActivityService.getLastGameServerConnectionBefore(wu, to),
                remarkText = buildRemarkText(records, monthMode),
                // Tagespunkte nur im Wochenmodus; im Monat waeren es 28-31 Spalten.
                availabilityMap = if (monthMode) emptyMap()
                else records.firstOrNull()?.let { supportActivityService.getAvailabilityMap(it) } ?: emptyMap(),
                absenceMap = if (monthMode) emptyMap() else absenceMap,
                absenceDayCount = absenceMap.count { it.value != null },
            )
        }

        model.addAttribute("rows", rows)
        model.addAttribute("showRatings", showRatings)
        model.addAttribute("mode", if (monthMode) "month" else "week")
        model.addAttribute("availableWeekStarts", supportActivityService.getAvailableWeekStarts())
        model.addAttribute("selectedWeekStart", selectedWeekStart)
        model.addAttribute("availableMonths", supportActivityService.getAvailableMonths().map { it.toOption() })
        model.addAttribute("selectedMonth", selectedMonth.toString())
        model.addAttribute("selectedMonthLabel", selectedMonth.toOption().label)
        // Short day names in the language of the page ("Mo." → "Mo", "Mon")
        val locale = LocaleContextHolder.getLocale()
        model.addAttribute("weekDayNames", DayOfWeek.entries.map { it.getDisplayName(TextStyle.SHORT, locale).removeSuffix(".") })
        return "activity/support"
    }

    /** Wochenmodus: der eine Text. Monatsmodus: alle Wochen-Bemerkungen mit ihrem KW-Datum. */
    private fun buildRemarkText(records: List<SupportWeeklyRecord>, monthMode: Boolean): String {
        val withRemark = records.filter { it.remark.isNotBlank() }.sortedBy { it.weekStart }
        if (withRemark.isEmpty()) return ""
        if (!monthMode) return withRemark.first().remark
        return withRemark.joinToString("\n\n") {
            messages.get("activity.support.week-from", SystemTime.format(it.weekStart, messages.get("format.date"))) + "\n" + it.remark
        }
    }

    /** Dropdown entry: technical value (`2026-07`) + label in the language of the page ("July 2026"). */
    data class MonthOption(val value: String, val label: String)

    private fun YearMonth.toOption() =
        MonthOption(toString(), format(DateTimeFormatter.ofPattern("MMMM yyyy", LocaleContextHolder.getLocale())))
}
