package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.entities.SecurityWhitelist
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.time.utcNow

/**
 * Einen Spieler auf die Security-Whitelist setzen und den Spielserver informieren — gemeinsam für
 * die Whitelist-Seite, die CheaterStats-Übersicht und die Akte.
 */
class SecurityWhitelistEntries(
    private val repository: SecurityWhitelistRepository,
    private val fiveMApiService: FiveMApiService,
) {

    /** `false`, wenn der Spieler schon auf der Whitelist steht (dann ändert sich nichts). */
    fun add(user: User, by: WebUser, reason: String, bypassAccountAge: Boolean, bypassCheaterStats: Boolean): Boolean {
        if (repository.existsByUser(user)) return false
        repository.save(SecurityWhitelist(
            user = user,
            reason = reason,
            whitelistedBy = by.user,
            whitelistedAt = utcNow(),
            bypassAccountAge = bypassAccountAge,
            bypassCheaterStats = bypassCheaterStats,
        ))
        fiveMApiService.updateWhitelist(user.discordId, true, by.user.username, reason)
        return true
    }
}
