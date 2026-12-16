package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.ImmigrationLog
import de.topicelite.admin_panel.entities.IngameReport
import de.topicelite.admin_panel.entities.IngameReportBlock
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.entities.UserDiscordSanction
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.entities.UserObservationHistory
import de.topicelite.admin_panel.entities.UserTempBan
import de.topicelite.admin_panel.entities.UserWarn
import de.topicelite.admin_panel.models.ActivityItem
import org.hibernate.Hibernate

/** Was in der Akte (`/user/{discordIdLong}/view`) als Verlauf zusammenläuft. */
internal class UserRecordHistory(
    val warns: List<UserWarn>,
    val tempBans: List<UserTempBan>,
    val bans: List<UserBan>,
    val discordSanctions: List<UserDiscordSanction>,
    val notes: List<UserNote>,
    val analyzeNotes: List<UserNote>,
    val observations: List<UserObservationHistory>,
    val immigrationLogs: List<ImmigrationLog>,
) {
    /** Avatare der beteiligten Teammitglieder rendert das Template nach dem Ende der Transaktion. */
    fun initializeAvatars() {
        (warns.flatMap { listOfNotNull(it.fromUser, it.revokedBy) } +
            tempBans.flatMap { listOfNotNull(it.fromUser, it.revokedBy) } +
            bans.flatMap { listOfNotNull(it.fromUser, it.revokedBy) } +
            discordSanctions.flatMap { listOfNotNull(it.fromUser, it.revokedBy) } +
            notes.mapNotNull { it.fromUser } +
            analyzeNotes.mapNotNull { it.fromUser } +
            immigrationLogs.mapNotNull { it.performedBy.user })
            .toSet()
            .forEach { Hibernate.initialize(it.webUser) }
    }

    /** Alles aus dem Verlauf und die Discord-/FiveM-Ereignisse des Users, neueste zuerst. */
    fun activities(user: User): List<ActivityItem> {
        val activities = mutableListOf<ActivityItem>()
        warns.forEach { activities.add(ActivityItem.fromWarn(it)) }
        tempBans.forEach { activities.add(ActivityItem.fromTempBan(it)) }
        bans.forEach { activities.add(ActivityItem.fromBan(it)) }
        discordSanctions.forEach { activities.add(ActivityItem.fromDiscordSanction(it)) }
        notes.forEach { activities.add(ActivityItem.fromUserNote(it)) }
        analyzeNotes.forEach { activities.add(ActivityItem.fromUserNote(it)) }
        observations.forEach { activities.add(ActivityItem.fromObservationHistory(it)) }
        immigrationLogs.forEach { activities.add(ActivityItem.fromImmigrationLog(it)) }
        user.discordJoinDate.forEach { activities.add(ActivityItem.fromDiscordJoin(it)) }
        user.discordLeaveDate.forEach { activities.add(ActivityItem.fromDiscordLeave(it)) }
        user.fiveMUser?.characterEvents?.forEach { activities.add(ActivityItem.fromFiveMCharEvent(it)) }
        user.fiveMUser?.events?.forEach { activities.add(ActivityItem.fromFiveMUserEvent(it)) }
        activities.sortByDescending { it.timeStamp }
        return activities
    }
}

/** Reiter „Reports“ der Akte (`user/view.html`): Zähler, Report-Verbot und die letzten Reports. */
data class ReportRecordInfo(
    val block: IngameReportBlock?,
    val asReporter: Long,
    val involved: Long,
    val canBlock: Boolean,
    val canView: Boolean,
    val rows: List<ReportRecordRow>,
)

/** Ein Report in der Akte; [reporter] = der Spieler hat ihn selbst gemeldet, sonst wurde er darin erfasst. */
data class ReportRecordRow(val report: IngameReport, val reporter: Boolean)
