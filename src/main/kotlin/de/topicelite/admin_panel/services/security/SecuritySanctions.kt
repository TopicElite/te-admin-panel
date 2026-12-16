package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.services.database.UserBanService

/** Die Folgen einer Sicherheitsprüfung: Sicherheitsbann oder Meldung an das Team. */
internal class SecuritySanctions(
    private val userBanService: UserBanService,
    private val notificationService: NotificationService,
) {
    fun hasActiveBan(user: User): Boolean = userBanService.hasActiveSecurityBan(user)

    fun ban(
        user: User,
        reason: String,
        additionalInfo: Map<String, Any>,
        connectionId: Int,
        cheaterStatsData: List<CheaterStatsServerEntry>? = null,
    ) {
        userBanService.executeSecurityBan(user, reason, connectionId)
        notificationService.sendSecurityBanNotification(user, reason, additionalInfo, cheaterStatsData)
    }

    /** Ohne Bann erfährt das Team über den Flag-Kanal davon, sonst stünde der Treffer nur in der DB. */
    fun flag(user: User, findings: List<String>, blocked: Boolean) {
        notificationService.sendCheaterStatsPlayerFlagged(user = user, findings = findings, blocked = blocked)
    }
}
