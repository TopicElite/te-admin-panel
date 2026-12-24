package de.topicelite.admin_panel.driver.controllers.api

import org.springframework.web.bind.annotation.RequestAttribute
import de.topicelite.admin_panel.services.fivem.FiveMApiKeyFilterService
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.services.fivem.BridgeRoute
import de.topicelite.admin_panel.services.fivem.BridgeRouteKind
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.driver.controllers.api.InternalAdminController.ErrorResponse
import de.topicelite.admin_panel.driver.controllers.api.InternalAdminController.SuccessResponse
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.database.UserWarnService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.settings.AllRightsGroupService
import de.topicelite.admin_panel.services.settings.CharPermissionService
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDateTime

/**
 * Bans and warnings from the IC menu of te_staff. The admin in the body is checked here, not taken on
 * trust ([mayExecute]). Signed by the bridge (`FiveMApiKeyFilterService`).
 */
@RestController
@RequestMapping("/api/internal/admin")
class InternalSanctionController(
    private val userService: UserService,
    private val webUserRepository: WebUserRepository,
    private val userBanService: UserBanService,
    private val userTempBanService: UserTempBanService,
    private val userWarnService: UserWarnService,
    private val fiveMApiService: FiveMApiService,
    private val notificationService: NotificationService,
    private val allRightsGroupService: AllRightsGroupService,
    private val icPermissionGroupService: IcPermissionGroupService,
    private val charPermissionService: CharPermissionService,
    private val templates: DiscordTemplateService,
) {
    private val logger = LoggerFactory.getLogger(InternalAdminController::class.java)

    data class BanRequest(
        val adminDiscordId: String,
        val targetDiscordId: String,
        val reason: String,
        /** Minutes from the IC menu; `null` = permanent ban, otherwise a temporary ban. */
        val duration: Int? = null,
        val notifyUser: Boolean = false,
    )

    data class WarnRequest(
        val adminDiscordId: String,
        val targetDiscordId: String,
        val reason: String,
        val verbal: Boolean = false,
        val notifyUser: Boolean = false,
    )

    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @PostMapping("/ban")
    fun banPlayer(@RequestBody request: BanRequest, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<*> {
        val adminId = BridgeDiscordIds.parse(request.adminDiscordId)
            ?: return badRequest("Invalid Discord ID of the admin.")
        val targetId = BridgeDiscordIds.parse(request.targetDiscordId)
            ?: return badRequest("Invalid Discord ID of the target.")
        val endTime = when (val d = IcBanDuration.parse(request.duration)) {
            is IcBanDuration.Invalid -> return badRequest(d.message)
            is IcBanDuration.Permanent -> null
            is IcBanDuration.Temporary -> d.endTime(utcNow())
        }

        return try {
            // The admin is checked before the target user is created.
            val adminUser = userService.getByDiscordIdLong(adminId)
            if (!mayExecute(adminUser, server) { it.canBan }) {
                logger.warn("[IC Admin] Ban rejected: {} has no ban permission", request.adminDiscordId)
                return ResponseEntity.status(403).body(ErrorResponse(error = "No right to ban."))
            }
            val targetUser = userService.checkUserAndCreateByDiscordIdLong(targetId)
                ?: return badRequest("Target user not found.")
            executeBan(request, targetUser, adminUser, endTime)
        } catch (e: UserNotFoundException) {
            ResponseEntity.status(404).body(ErrorResponse(error = "Admin user not found."))
        }
    }

    private fun executeBan(request: BanRequest, targetUser: User, adminUser: User, endTime: LocalDateTime?): ResponseEntity<*> {
        val result = if (endTime != null)
            userTempBanService.executeTempBan(targetUser, adminUser, request.reason, endTime)
        else
            userBanService.executeBan(targetUser, adminUser, request.reason)
        if (!result.startsWith("Erfolgreich")) return ResponseEntity.status(500).body(ErrorResponse(error = result))

        if (request.notifyUser) {
            fiveMApiService.postSendMessageToPlayer(
                source = targetUser.fiveMUser?.activeId,
                discordId = request.targetDiscordId,
                title = templates.gameText(GameTextKind.INGAME_BANNED),
                message = request.reason,
                type = "error"
            )
        }
        logger.info("[IC Admin] Ban: {} banned {} until {} — {}", request.adminDiscordId, request.targetDiscordId, endTime ?: "permanent", request.reason)
        return ResponseEntity.ok(SuccessResponse(success = true,
            message = if (endTime != null) "The player was banned for ${request.duration} minutes." else "The player was banned."))
    }

    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @PostMapping("/warn")
    fun warnPlayer(@RequestBody request: WarnRequest, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<*> {
        val adminId = BridgeDiscordIds.parse(request.adminDiscordId)
            ?: return badRequest("Invalid Discord ID of the admin.")
        val targetId = BridgeDiscordIds.parse(request.targetDiscordId)
            ?: return badRequest("Invalid Discord ID of the target.")

        return try {
            val adminUser = userService.getByDiscordIdLong(adminId)
            if (!mayExecute(adminUser, server) { it.canWarn }) {
                logger.warn("[IC Admin] Warn rejected: {} has no warn permission", request.adminDiscordId)
                return ResponseEntity.status(403).body(ErrorResponse(error = "No right to warn."))
            }
            val targetUser = userService.checkUserAndCreateByDiscordIdLong(targetId)
                ?: return badRequest("Target user not found.")

            userWarnService.executeWarn(targetUser, adminUser, request.reason, request.verbal)
            if (request.notifyUser) notifyWarned(request, targetUser, targetId)

            logger.info("[IC Admin] Warn: {} warned {} (verbal={}) — {}", request.adminDiscordId, request.targetDiscordId, request.verbal, request.reason)
            ResponseEntity.ok(SuccessResponse(success = true, message = "The warning was issued."))
        } catch (e: UserNotFoundException) {
            ResponseEntity.status(404).body(ErrorResponse(error = "User not found."))
        }
    }

    private fun notifyWarned(request: WarnRequest, targetUser: User, targetId: DiscordId) {
        notificationService.sendSanctionInformationToUser(
            targetId,
            DiscordMessageKind.NOTICE_WARN,
            mapOf("reason" to request.reason, "warn.type" to notificationService.warnType(request.verbal)),
        )
        fiveMApiService.postSendMessageToPlayer(
            source = targetUser.fiveMUser?.activeId,
            discordId = request.targetDiscordId,
            title = templates.gameText(if (request.verbal) GameTextKind.INGAME_WARNED_VERBAL else GameTextKind.INGAME_WARNED),
            message = request.reason,
            type = "warning"
        )
    }

    /**
     * May the admin from the body run the action? Mirrors the two ways te_staff hands out a session:
     * globally like `/rank` ([de.topicelite.admin_panel.entities.WebUser.activeStaff]; the FiveM group with all IC
     * rights = bypass as in `HasPermission`, [AllRightsGroupService]) and per character (`CharIcPermission`, rank `char`).
     * Blocked users never, except owners. The duty requirement is checked by te_staff alone. Groups count only
     * on the [server] they apply on.
     */
    private fun mayExecute(adminUser: User, server: GameServer?, granted: (IcPermissions) -> Boolean): Boolean {
        val webUser = webUserRepository.findByUser(adminUser).orElse(null)
        if (webUser?.blocked == true && !webUser.panelOwner) return false
        if (webUser != null && webUser.activeStaffOn(server)) {
            if (allRightsGroupService.holds(adminUser, server)) return true
            if (granted(icPermissionGroupService.computeEffectivePermissions(webUser, server))) return true
        }
        return charPermissionService.getIcPermissionsForUser(adminUser)
            .any { granted(charPermissionService.computeEffectiveCharIcPermissions(it, server)) }
    }

    private fun badRequest(error: String): ResponseEntity<ErrorResponse> = ResponseEntity.badRequest().body(ErrorResponse(error = error))
}
