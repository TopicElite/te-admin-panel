package de.topicelite.admin_panel.driver.controllers.api

import org.springframework.web.bind.annotation.RequestAttribute
import de.topicelite.admin_panel.services.fivem.FiveMApiKeyFilterService
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.services.fivem.BridgeRoute
import de.topicelite.admin_panel.services.fivem.BridgeRouteKind
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.on
import de.topicelite.admin_panel.services.settings.IcPermissionFlags
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMApiEventService
import de.topicelite.admin_panel.services.settings.AllRightsGroupService
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import de.topicelite.admin_panel.services.settings.MaintenanceService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * Internal routes for the IC menu of te_staff: rank and IC rights, player info, action log, maintenance
 * state. Groups and ACEs: [InternalGroupController]; bans and warnings: [InternalSanctionController].
 * Every route goes through the bridge filter (`FiveMApiKeyFilterService`: signature, source IP, replay).
 */
@RestController
@RequestMapping("/api/internal/admin")
class InternalAdminController(
    private val userService: UserService,
    private val userRepository: UserRepository,
    private val webUserRepository: WebUserRepository,
    private val userFivemGroupService: UserFivemGroupService,
    private val icPermissionGroupService: IcPermissionGroupService,
    private val maintenanceService: MaintenanceService,
    private val fiveMApiEventService: FiveMApiEventService,
    private val allRightsGroupService: AllRightsGroupService,
) {
    private val logger = LoggerFactory.getLogger(InternalAdminController::class.java)

    data class RankResponse(
        val rank: String,
        val permissions: Map<String, Boolean>,
        val dutyRequired: Boolean = false,
        /** Member of the FiveM group with all IC rights (setting `ic-menu.all-rights-group`): te_staff skips every right check. */
        val allRights: Boolean = false,
        val groupName: String? = null,
        val groupColor: String? = null,
        // Design settings of the web user (lower case), taken over by the IC menu when it opens. They travel
        // through the permissions map to the NUI (te_bridge service.lua). The NUI does not read
        // `designDensity` yet; an unknown field is ignored there.
        val designTheme: String,
        val designCorners: String,
        val designAccent: String,
        val designDensity: String,
    )

    data class ActionLogRequest(
        val adminDiscordId: String,
        val targetDiscordId: String?,
        val action: String,
        val reason: String?,
        /** From the event queue of te_bridge, optional (`FiveMApiEventService`). */
        val occurredAt: Long? = null,
        val eventId: String? = null,
    )

    data class SuccessResponse(val success: Boolean, val message: String)
    data class ErrorResponse(val success: Boolean = false, val error: String)

    data class PlayerInfoResponse(
        val discordId: String,
        val isObserved: Boolean,
        val groupColor: String?,
        val groupName: String?,
    )

    data class MaintenanceStateResponse(
        val active: Boolean,
        val title: String,
        val message: String,
    )

    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/rank/{discordId}")
    fun getRank(@PathVariable discordId: String, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<*> {
        val id = BridgeDiscordIds.parse(discordId) ?: return invalidDiscordId(discordId)
        return try {
            val user = userService.getByDiscordIdLong(id)
            val webUser = webUserRepository.findByUser(user).orElse(null)
                ?: return forbidden("This user has no web access.")
            if (!webUser.activeStaffOn(server)) return forbidden("The user is locked or inactive.")

            val ic = icPermissionGroupService.computeEffectivePermissions(webUser, server)
            if (!IcPermissionFlags.hasAnyRight(ic)) return forbidden("No IC rights.")
            ResponseEntity.ok(rankOf(user, webUser, ic, server))
        } catch (e: UserNotFoundException) {
            forbidden("User not found.")
        }
    }

    private fun rankOf(user: User, webUser: WebUser, ic: IcPermissions, server: GameServer?): RankResponse {
        val group = webUser.icPermissionGroup.on(server)
        return RankResponse(
            rank = userFivemGroupService.getGroupNamesForUser(user, server).firstOrNull() ?: "none",
            permissions = IcRankPermissions.of(ic),
            dutyRequired = icPermissionGroupService.isDutyRequired(webUser, server),
            allRights = allRightsGroupService.holds(user, server),
            groupName = group?.name,
            groupColor = group?.color,
            designTheme = webUser.designTheme.name.lowercase(),
            designCorners = webUser.designCorners.name.lowercase(),
            designAccent = webUser.designAccent.name.lowercase(),
            designDensity = webUser.designDensity.name.lowercase(),
        )
    }

    /** Observation flag and IC group of the players online (comma-separated Discord IDs). */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/players-info")
    fun getPlayersInfo(@RequestParam discordIds: String, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<List<PlayerInfoResponse>> {
        val ids = discordIds.split(",").mapNotNull { BridgeDiscordIds.parse(it.trim())?.value }
        if (ids.isEmpty()) return ResponseEntity.ok(emptyList())

        val users = userRepository.findByDiscordIdLongIn(ids)
        val webUserByDiscordId = webUserRepository.findByUserIn(users).associateBy { it.user.discordIdLong }
        return ResponseEntity.ok(users.map { user ->
            val icGroup = webUserByDiscordId[user.discordIdLong]?.icPermissionGroup.on(server)
            PlayerInfoResponse(
                discordId = user.discordIdLong.toString(),
                isObserved = user.observation,
                groupColor = icGroup?.color,
                groupName = icGroup?.name,
            )
        })
    }

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/log")
    fun logAction(@RequestBody request: ActionLogRequest): ResponseEntity<SuccessResponse> {
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        fiveMApiEventService.once(request.eventId, "ADMIN_ACTION", time) {
            logger.info(
                "[IC Admin] Action '{}' by {} on {} — reason: {}{}",
                request.action,
                request.adminDiscordId,
                request.targetDiscordId ?: "Server",
                request.reason ?: "-",
                if (time.live) "" else " (delivered late, happened at ${time.timestamp})"
            )
        } ?: return ResponseEntity.ok(SuccessResponse(success = true, message = "Event already processed."))
        return ResponseEntity.ok(SuccessResponse(success = true, message = "Logged."))
    }

    /**
     * Fetched by te_staff at resource start, so a restart does not lose the maintenance state. The maintenance
     * mode belongs to the main server; every other server hears "inactive".
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/maintenance")
    fun getMaintenance(@RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<MaintenanceStateResponse> {
        val config = maintenanceService.findOrCreate()
        val active = config.active && (server == null || server.primaryServer)
        return ResponseEntity.ok(MaintenanceStateResponse(active, config.title, config.message))
    }

    companion object {
        internal fun invalidDiscordId(raw: String): ResponseEntity<ErrorResponse> =
            ResponseEntity.badRequest().body(ErrorResponse(error = "Invalid Discord ID: $raw"))

        private fun forbidden(error: String): ResponseEntity<ErrorResponse> =
            ResponseEntity.status(403).body(ErrorResponse(error = error))
    }
}
