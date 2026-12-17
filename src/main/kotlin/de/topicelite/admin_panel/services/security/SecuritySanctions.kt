package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.services.database.UserBanService

/** Consequences of a security check: security ban or a notification to the team. */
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

    /** Without a ban the team learns of it via the flag channel, otherwise the hit would only sit in the DB. */
    fun flag(user: User, findings: List<String>, blocked: Boolean) {
        notificationService.sendCheaterStatsPlayerFlagged(user = user, findings = findings, blocked = blocked)
    }
}
