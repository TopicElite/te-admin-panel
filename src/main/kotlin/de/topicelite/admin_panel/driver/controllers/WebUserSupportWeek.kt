package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.SupportWeeklyRecord
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.database.ImmigrationService
import de.topicelite.admin_panel.services.database.StaffDutyService
import de.topicelite.admin_panel.services.database.WebUserAbsenceService
import de.topicelite.admin_panel.services.support.SupportActivityService
import de.topicelite.admin_panel.services.support.SupportRatingService
import de.topicelite.admin_panel.time.SystemTime
import org.springframework.ui.Model

/**
 * Reiter „Support“ der Profilseite eines Teammitglieds: eine Woche (aktuelle oder `?week=`). Zahlen aus
 * denselben Rohdaten wie die Übersicht `/activity/support`, sonst zeigten Übersicht und Profil
 * verschiedene Werte (`docs/handbook/team.md#support-activity`).
 */
class WebUserSupportWeek(
    private val supportActivityService: SupportActivityService,
    private val webUserAbsenceService: WebUserAbsenceService,
    private val immigrationService: ImmigrationService,
    private val staffDutyService: StaffDutyService,
    private val supportRatingService: SupportRatingService,
) {

    fun addTo(model: Model, webUser: WebUser, selectedWebUser: WebUser, week: Long?) {
        val selectedRecord = if (week != null) {
            supportActivityService.getRecordById(week)
        } else {
            supportActivityService.getOrCreateCurrentWeekRecord(selectedWebUser)
        }
        model.addAttribute("selectedSupportRecord", selectedRecord)
        model.addAttribute("allSupportRecords", supportActivityService.getWeekRecords(selectedWebUser))
        model.addAttribute("supportMoves", supportActivityService.getMoves(selectedWebUser, selectedRecord))
        model.addAttribute("availabilityMap", supportActivityService.getAvailabilityMap(selectedRecord))
        addWeeklyCounts(model, selectedWebUser, selectedRecord)
        model.addAttribute("liveLastConnection", supportActivityService.getLastGameServerConnection(selectedRecord, selectedWebUser))
        model.addAttribute("absenceMap", webUserAbsenceService.getAbsenceMap(
            selectedWebUser, SystemTime.dateOf(selectedRecord.weekStart), SystemTime.dateOf(selectedRecord.weekEnd)))
        addDutyTimes(model, selectedWebUser, selectedRecord)
        // Ø Sterne der gewählten Woche — nur mit dem Bewertungs-Recht, gleiche Methode wie die Übersicht.
        if (webUser.permissions.canViewSupportRatings) {
            model.addAttribute(
                "weeklyRating",
                supportRatingService.getRatingAverageGrouped(listOf(selectedWebUser), selectedRecord.weekStart, selectedRecord.weekEnd)[selectedWebUser.id]
            )
        }
    }

    private fun addWeeklyCounts(model: Model, selectedWebUser: WebUser, record: SupportWeeklyRecord) {
        val single = listOf(selectedWebUser)
        val weeklyHours = supportActivityService
            .calculateIcHoursGrouped(single, record.weekStart, record.weekEnd)[selectedWebUser.id] ?: 0.0
        model.addAttribute("weeklyHours", weeklyHours)
        val voiceSupportCount = supportActivityService
            .countVoiceSupportGrouped(single, record.weekStart, record.weekEnd)[selectedWebUser.id] ?: 0
        model.addAttribute("voiceSupportCount", voiceSupportCount)
        val ticketCount = supportActivityService
            .getTicketMessageCountsGrouped(single, record.weekStart, record.weekEnd)[selectedWebUser.id]
        model.addAttribute("ticketMessageCount", ticketCount?.value ?: 0)
        model.addAttribute("ticketMessagesExact", ticketCount?.exact ?: true)
    }

    /** Einreise-Dienst (te_bridge, Bereich immigration) und Duty-Modus (te_staff) sind getrennte Zeiten. */
    private fun addDutyTimes(model: Model, selectedWebUser: WebUser, record: SupportWeeklyRecord) {
        model.addAttribute("immigrationDutySeconds", immigrationService.getTotalDutySeconds(selectedWebUser, record.weekStart, record.weekEnd))
        model.addAttribute("immigrationDutyCount", immigrationService.getDutySessionCount(selectedWebUser, record.weekStart, record.weekEnd))
        model.addAttribute("staffDutySeconds", staffDutyService.getTotalDutySeconds(selectedWebUser, record.weekStart, record.weekEnd))
        model.addAttribute("staffDutyCount", staffDutyService.getDutySessionCount(selectedWebUser, record.weekStart, record.weekEnd))
    }
}
