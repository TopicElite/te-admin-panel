package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.models.UserBanModel
import de.topicelite.admin_panel.models.UserTempBanModel
import de.topicelite.admin_panel.models.UserWarnModel
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.database.UserWarnService
import de.topicelite.admin_panel.services.database.UserWhitelistService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.time.DiscordTimestamps
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam

/**
 * Sanktionen aus der Akte (`/user/{discordIdLong}/…`): Warn, Zeitbann, Bann, IC-Whitelist und Kick.
 * Angelegt wird über die `execute…`-Methoden der Services
 */
@Controller
class UserSanctionController(
    private val userService: UserService,
    private val userWarnService: UserWarnService,
    private val userTempBanService: UserTempBanService,
    private val userBanService: UserBanService,
    private val userWhitelistService: UserWhitelistService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMApiService: FiveMApiService,
    private val notificationService: NotificationService,
) {

    @PostMapping("/user/{discordIdLong}/warn/create")
    fun postCreateUserWarn(model: UserWarnModel, authentication: Authentication, @PathVariable discordIdLong: Long): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canWarn) { return "$redirectUrl?noPermissionForWarn" }

        try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong)
            val fromUser = webUser.user
            if (affectedUser == null || fromUser.discordIdLong == 0L) { return "$redirectUrl?errorCreateWarn" }

            userWarnService.executeWarn(affectedUser, fromUser, model.reason ?: "N/A", model.verbal)

            if (model.sendInfoToUser) {
                notificationService.sendSanctionInformationToUser(
                    affectedUser.discordId,
                    DiscordMessageKind.NOTICE_WARN,
                    mapOf("reason" to model.reason.orEmpty(), "warn.type" to notificationService.warnType(model.verbal)),
                )
                fiveMApiService.postShowSanctionPresenter(affectedUser.fiveMUser?.activeId, discordIdLong.toString(), model.reason ?: "N/A", fromUser.username)
            }

            return Flash.success("user.msg.success-warn-creation", redirectUrl)
        } catch (e: UserNotFoundException) {
            e.printStackTrace()
            return "$redirectUrl?errorCreateWarn"
        }
    }

    @PostMapping("/user/{discordIdLong}/warn/{warnId}/revoke")
    fun postRevokeUserWarn(@RequestParam(required = false) revokeReason: String?, authentication: Authentication, @PathVariable discordIdLong: Long, @PathVariable warnId: Long): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRevokeWarn) { return "$redirectUrl?noPermissionForRevokeWarn" }

        try {
            val revokedByUser = webUser.user
            if (revokedByUser.discordIdLong == 0L || revokeReason.isNullOrBlank()) { return "$redirectUrl?errorRevokeWarn" }

            val success = userWarnService.revokeWarn(warnId, revokedByUser, revokeReason)
            return if (success) Flash.success("user.msg.success-revoke-warn", redirectUrl) else "$redirectUrl?errorRevokeWarn"
        } catch (e: UserNotFoundException) {
            e.printStackTrace()
            return "$redirectUrl?errorRevokeWarn"
        }
    }

    @PostMapping("/user/{discordIdLong}/tempban/create")
    fun postCreateUserTempBan(model: UserTempBanModel, authentication: Authentication, @PathVariable discordIdLong: Long): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canTempBan) { return "$redirectUrl?noPermissionForTempBan" }

        try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong)
            val fromUser = webUser.user
            if (affectedUser == null || fromUser.discordIdLong == 0L) { return "$redirectUrl?errorCreateTempBan" }

            // Eingabe = Wanduhr der Systemzeitzone, gespeichert wird UTC (docs/development.md#times)
            val endUtc = model.endTimeStamp?.let(SystemTime::toUtc)
            if (endUtc == null || endUtc.isBefore(utcNow().plusMinutes(MIN_TEMP_BAN_MINUTES))) {
                return "$redirectUrl?errorTempBanTimeTooShort"
            }

            userTempBanService.executeTempBan(affectedUser, fromUser, model.reason ?: "N/A", endUtc)

            if (model.sendInfoToUser) {
                notificationService.sendSanctionInformationToUser(
                    affectedUser.discordId,
                    DiscordMessageKind.NOTICE_TEMP_BAN,
                    mapOf(
                        "reason" to model.reason.orEmpty(),
                        "until" to DiscordTimestamps.full(endUtc),
                    ),
                )
            }

            return Flash.success("user.msg.success-temp-ban-creation", redirectUrl)
        } catch (e: UserNotFoundException) {
            e.printStackTrace()
            return "$redirectUrl?errorCreateTempBan"
        }
    }

    @PostMapping("/user/{discordIdLong}/tempban/{tempBanId}/revoke")
    fun postRevokeUserTempBan(@RequestParam(required = false) revokeReason: String?, authentication: Authentication, @PathVariable discordIdLong: Long, @PathVariable tempBanId: Long, @RequestParam(required = true) dependent: Boolean): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRevokeTempBan) { return "$redirectUrl?noPermissionForRevokeTempBan" }

        try {
            val revokedByUser = webUser.user
            if (revokedByUser.discordIdLong == 0L || revokeReason.isNullOrBlank()) { return "$redirectUrl?errorRevokeTempBan" }

            if (dependent) {
                userTempBanService.revokeAllRelatedTempBans(userTempBanService.getById(tempBanId), revokedByUser, revokeReason)
                return Flash.success("user.msg.success-revoke-temp-ban", redirectUrl)
            }

            val success = userTempBanService.revokeTempBan(tempBanId, revokedByUser, revokeReason)
            return if (success) Flash.success("user.msg.success-revoke-temp-ban", redirectUrl) else "$redirectUrl?errorRevokeTempBan"
        } catch (e: UserNotFoundException) {
            e.printStackTrace()
            return "$redirectUrl?errorRevokeTempBan"
        }
    }

    @PostMapping("/user/{discordIdLong}/ban/create")
    fun postCreateUserBan(model: UserBanModel, authentication: Authentication, @PathVariable discordIdLong: Long): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canBan) { return "$redirectUrl?noPermissionForBan" }

        try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong)
            val fromUser = webUser.user
            if (affectedUser == null || fromUser.discordIdLong == 0L) { return "$redirectUrl?errorCreateBan" }

            val message = userBanService.executeBan(affectedUser, fromUser, model.reason ?: "N/A")

            if (model.sendInfoToUser) {
                notificationService.sendSanctionInformationToUser(
                    affectedUser.discordId,
                    DiscordMessageKind.NOTICE_BAN,
                    mapOf("reason" to model.reason.orEmpty()),
                )
            }

            return if (message.startsWith("Erfolgreich:")) Flash.success("user.msg.success-ban-creation", redirectUrl) else "$redirectUrl?errorCreateBan"
        } catch (e: UserNotFoundException) {
            e.printStackTrace()
            return "$redirectUrl?errorCreateBan"
        }
    }

    @PostMapping("/user/{discordIdLong}/ban/{banId}/revoke")
    fun postRevokeUserBan(@RequestParam(required = false) revokeReason: String?, authentication: Authentication, @PathVariable discordIdLong: Long, @PathVariable banId: Long, @RequestParam(required = true) dependent: Boolean): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRevokeBan) { return "$redirectUrl?noPermissionForRevokeBan" }

        try {
            val revokedByUser = webUser.user
            if (revokedByUser.discordIdLong == 0L || revokeReason.isNullOrBlank()) { return "$redirectUrl?errorRevokeBan" }

            val revoked = if (dependent) {
                userBanService.revokeAllRelatedBans(userBanService.getById(banId), revokedByUser, revokeReason)
            } else {
                listOfNotNull(userBanService.revokeBan(banId, revokedByUser, revokeReason))
            }
            if (revoked.isEmpty()) return "$redirectUrl?errorRevokeBan"
            return antiCheatOutcome(redirectUrl, revoked, successKey = "user.msg.success-revoke-ban")
        } catch (e: UserNotFoundException) {
            e.printStackTrace()
            return "$redirectUrl?errorRevokeBan"
        }
    }

    /** „Erneut senden“ an einem aufgehobenen Ban, dessen WaveShield-Entbannung fehlschlug. */
    @PostMapping("/user/{discordIdLong}/ban/{banId}/anticheat-retry")
    fun postRetryAntiCheatUnban(authentication: Authentication, @PathVariable discordIdLong: Long, @PathVariable banId: Long): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRevokeBan) { return "$redirectUrl?noPermissionForRevokeBan" }
        val ban = userBanService.retryAntiCheatUnban(banId) ?: return "$redirectUrl?errorRevokeBan"
        return antiCheatOutcome(redirectUrl, listOf(ban), successKey = "user.msg.success-retry-anti-cheat")
    }

    /** Im Panel aufgehoben, bei WaveShield aber nicht: das muss der Supporter sofort sehen. */
    private fun antiCheatOutcome(redirectUrl: String, bans: List<UserBan>, successKey: String): String =
        if (bans.any { it.antiCheatUnbanStatus == AntiCheatUnbanStatus.FAILED }) "$redirectUrl?warnRevokeBanAntiCheat"
        else Flash.success(successKey, redirectUrl)

    @PostMapping("/user/{discordIdLong}/whitelist/grant")
    fun postGrantWhitelist(authentication: Authentication, @PathVariable discordIdLong: Long): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canWhitelist) return "$redirectUrl?noPermissionForWhitelist"
        val affectedUser = userService.findOrCreateForPath(discordIdLong) ?: return "$redirectUrl?errorWhitelist"
        userWhitelistService.addWhitelistToAffectedUser(affectedUser, webUser.user) ?: return "$redirectUrl?errorWhitelist"
        return Flash.success("user.whitelist.granted", redirectUrl)
    }

    @PostMapping("/user/{discordIdLong}/whitelist/{whitelistId}/revoke")
    fun postRevokeWhitelist(
        @RequestParam(required = false) revokeReason: String?,
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        @PathVariable whitelistId: Long,
    ): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRevokeWhitelist) return "$redirectUrl?noPermissionForRevokeWhitelist"
        if (revokeReason.isNullOrBlank()) return "$redirectUrl?errorRevokeWhitelist"
        val affectedUser = userService.findOrCreateForPath(discordIdLong) ?: return "$redirectUrl?errorRevokeWhitelist"
        // Nur eine Whitelist dieses Spielers: die ID aus dem Formular darf keinen fremden Eintrag treffen.
        val active = userWhitelistService.findActive(affectedUser)
        if (active?.id != whitelistId) return "$redirectUrl?errorRevokeWhitelist"
        val ok = userWhitelistService.revokeWhitelistFromAffectedUser(affectedUser, webUser.user, whitelistId, revokeReason.trim())
        return if (ok) Flash.success("user.whitelist.revoked", redirectUrl) else "$redirectUrl?errorRevokeWhitelist"
    }

    @PostMapping("/user/{discordIdLong}/fivem/player/kick")
    fun postKickPlayer(@RequestParam(required = false) reason: String?, authentication: Authentication, @PathVariable discordIdLong: Long): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canKickFiveMPlayer) { return "$redirectUrl?noPermissionForKickFiveMPlayer" }

        try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong) ?: return "$redirectUrl?errorKickFiveMPlayer"
            val success = fiveMApiService.postKickPlayer(affectedUser.fiveMUser?.activeId, affectedUser.discordId, reason.orEmpty(), webUser.user.username)
            return if (success) "$redirectUrl?fiveMPlayerKicked" else "$redirectUrl?errorKickFiveMPlayer"
        } catch (e: Exception) {
            e.printStackTrace()
            return "$redirectUrl?errorKickFiveMPlayer"
        }
    }

    private fun userView(discordIdLong: Long) = "redirect:/user/$discordIdLong/view"

    private companion object {
        /** Ein Zeitbann muss mindestens so weit in der Zukunft enden. */
        const val MIN_TEMP_BAN_MINUTES = 10L
    }
}
