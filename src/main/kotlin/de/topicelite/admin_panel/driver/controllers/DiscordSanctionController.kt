package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.services.DiscordSanctionService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import java.time.Duration

/**
 * Discord actions on the user page: timeout, lift timeout, ban, unban.
 * [DiscordSanctionService] does the work; here only rights, input and the result banner.
 */
@Controller
class DiscordSanctionController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val userService: UserService,
    private val discordSanctionService: DiscordSanctionService,
) {

    @PostMapping("/user/{discordIdLong}/discord/timeout")
    fun timeout(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        @RequestParam reason: String,
        @RequestParam durationMinutes: Long,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canDiscordTimeout) return redirect(discordIdLong, "discordError=noPermission")
        // Discord allows at most 28 days of timeout.
        if (durationMinutes !in 1..MAX_TIMEOUT_MINUTES || reason.isBlank()) return redirect(discordIdLong, "discordError=invalid")
        val affected = affected(discordIdLong) ?: return redirect(discordIdLong, "discordError=failed")
        return result(discordIdLong, discordSanctionService.timeout(affected, webUser.user, reason.trim(), Duration.ofMinutes(durationMinutes)))
    }

    /**
     * Revoking works like the other sanctions via the **card** in the history (`openRevokeModal`,
     * field `revokeReason`). The ID only identifies the entry — the revoke happens in Discord, and in the
     * panel all still active entries of the type are marked.
     */
    @PostMapping("/user/{discordIdLong}/discord/timeout/{sanctionId}/revoke")
    fun removeTimeout(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        @PathVariable sanctionId: Long,
        @RequestParam revokeReason: String,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRevokeDiscordTimeout) return redirect(discordIdLong, "discordError=noPermission")
        if (revokeReason.isBlank()) return redirect(discordIdLong, "discordError=invalid")
        val affected = affected(discordIdLong) ?: return redirect(discordIdLong, "discordError=failed")
        if (!discordSanctionService.belongsTo(sanctionId, affected)) return redirect(discordIdLong, "discordError=failed")
        return result(discordIdLong, discordSanctionService.removeTimeout(affected, webUser.user, revokeReason.trim()))
    }

    @PostMapping("/user/{discordIdLong}/discord/ban")
    fun ban(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        @RequestParam reason: String,
        @RequestParam(defaultValue = "0") deleteMessageHours: Int,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canDiscordBan) return redirect(discordIdLong, "discordError=noPermission")
        if (deleteMessageHours !in 0..168 || reason.isBlank()) return redirect(discordIdLong, "discordError=invalid")
        val affected = affected(discordIdLong) ?: return redirect(discordIdLong, "discordError=failed")
        return result(discordIdLong, discordSanctionService.ban(affected, webUser.user, reason.trim(), deleteMessageHours))
    }

    @PostMapping("/user/{discordIdLong}/discord/ban/{sanctionId}/revoke")
    fun unban(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        @PathVariable sanctionId: Long,
        @RequestParam revokeReason: String,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRevokeDiscordBan) return redirect(discordIdLong, "discordError=noPermission")
        if (revokeReason.isBlank()) return redirect(discordIdLong, "discordError=invalid")
        val affected = affected(discordIdLong) ?: return redirect(discordIdLong, "discordError=failed")
        if (!discordSanctionService.belongsTo(sanctionId, affected)) return redirect(discordIdLong, "discordError=failed")
        return result(discordIdLong, discordSanctionService.unban(affected, webUser.user, revokeReason.trim()))
    }

    private fun affected(discordIdLong: Long): User? = userService.findOrCreateForPath(discordIdLong)

    private fun result(discordIdLong: Long, result: DiscordSanctionService.Result): String =
        redirect(discordIdLong, (if (result.success) "discordOk=" else "discordError=") + result.code)

    private fun redirect(discordIdLong: Long, query: String) = "redirect:/user/$discordIdLong/view?$query"

    companion object {
        const val MAX_TIMEOUT_MINUTES = 28L * 24 * 60
    }
}
