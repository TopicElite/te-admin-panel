package de.topicelite.admin_panel.driver.controllers.api

import org.springframework.web.bind.annotation.RequestAttribute
import de.topicelite.admin_panel.services.fivem.FiveMApiKeyFilterService
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.services.fivem.BridgeRoute
import de.topicelite.admin_panel.services.fivem.BridgeRouteKind
import de.topicelite.admin_panel.driver.controllers.api.InternalAdminController.Companion.invalidDiscordId
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.settings.CharPermissionService
import de.topicelite.admin_panel.services.settings.FivemGroupConfigService
import de.topicelite.admin_panel.services.settings.UserAcePermissionService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * FiveM groups and ACEs for te_staff (players and characters, group definitions at resource start).
 * Signed by the bridge (`FiveMApiKeyFilterService`).
 */
@RestController
@RequestMapping("/api/internal/admin")
class InternalGroupController(
    private val userService: UserService,
    private val userFivemGroupService: UserFivemGroupService,
    private val userAcePermissionService: UserAcePermissionService,
    private val fivemGroupConfigService: FivemGroupConfigService,
    private val charPermissionService: CharPermissionService,
) {

    data class AceEntry(val ace: String, val value: String)
    data class IcGroupResponse(val group: String)
    data class UserConfigResponse(val groups: List<String>, val aces: List<AceEntry>)

    data class CharConfigResponse(
        val groups: List<String>,
        val aces: List<AceEntry>,
        val icGroupName: String?,
        val icGroupColor: String?,
        val icPermissions: Map<String, Boolean>,
        val dutyRequired: Boolean,
    )

    data class ResolveGroupResponse(
        val group: String,
        val groups: List<String>,
        val aces: List<AceEntry>,
    )

    /** @deprecated replaced by `/user-config/{discordId}`; only the first assigned FiveM group or `none`. */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/ic-group/{discordId}")
    fun getIcGroup(@PathVariable discordId: String, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<*> {
        val id = BridgeDiscordIds.parse(discordId) ?: return invalidDiscordId(discordId)
        return try {
            val groups = userFivemGroupService.getGroupNamesForUser(userService.getByDiscordIdLong(id), server)
            ResponseEntity.ok(IcGroupResponse(group = groups.firstOrNull() ?: "none"))
        } catch (e: UserNotFoundException) {
            ResponseEntity.ok(IcGroupResponse(group = "none"))
        }
    }

    /**
     * All FiveM groups and personal ACEs of a player, fetched by te_staff on `playerJoining`.
     * The default group is always part of it: without it a player with no assignment had no principal at
     * all, and the diff in te_staff would even remove a `group.user` set by `/resolve-group`.
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/user-config/{discordId}")
    fun getUserConfig(@PathVariable discordId: String, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<*> {
        val id = BridgeDiscordIds.parse(discordId) ?: return invalidDiscordId(discordId)
        return try {
            val user = userService.getByDiscordIdLong(id)
            val groups = fivemGroupConfigService.withDefaultGroup(userFivemGroupService.getGroupNamesForUser(user, server))
            ResponseEntity.ok(UserConfigResponse(groups = groups, aces = acesOf(user)))
        } catch (e: UserNotFoundException) {
            ResponseEntity.ok(UserConfigResponse(groups = fivemGroupConfigService.withDefaultGroup(emptyList()), aces = emptyList()))
        }
    }

    /** All rights of one character (`char1:abc…`), fetched by te_staff on `esx:playerLoaded`; 204 without character rights. */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/char-config")
    fun getCharConfig(@RequestParam charIdentifier: String, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<*> {
        val config = charPermissionService.getCharConfig(charIdentifier, server)
            ?: return ResponseEntity.noContent().build<Unit>()
        return ResponseEntity.ok(
            CharConfigResponse(
                groups = config.groups,
                aces = config.aces.map { AceEntry(it.ace, it.value) },
                icGroupName = config.icGroupName,
                icGroupColor = config.icGroupColor,
                icPermissions = config.icPermissions,
                dutyRequired = config.dutyRequired,
            )
        )
    }

    /** Every FiveM group with its ACEs, for `add_ace` at resource start: `{ "admin": [{ ace, value }], … }`. */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/group-aces")
    fun getGroupAces(): ResponseEntity<Map<String, List<AceEntry>>> =
        ResponseEntity.ok(
            fivemGroupConfigService.getAllGroupsWithAces()
                .mapValues { (_, aces) -> aces.map { AceEntry(it.ace, it.value) } }
        )

    /**
     * Like `/group-aces`, with priority, default flag and inheritance per group, for `add_principal`/`add_ace`
     * at resource start. `/group-aces` stays for older te_staff versions.
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/group-sync")
    fun getGroupSync(): ResponseEntity<List<FivemGroupConfigService.GroupSyncEntry>> =
        ResponseEntity.ok(fivemGroupConfigService.getGroupSyncPayload())

    /**
     * The ESX primary group of a player plus all groups and ACEs, asked before ESX runs
     * `CreateExtendedPlayer`. Combines the rights of the player (Discord ID) with those of the character
     * (`charIdentifier`, missing before the character choice) and always answers, without any assignment
     * with the default group.
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/resolve-group")
    fun resolveGroup(
        @RequestParam discordId: String,
        @RequestParam(required = false) charIdentifier: String?,
        @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?,
    ): ResponseEntity<*> {
        val id = BridgeDiscordIds.parse(discordId) ?: return invalidDiscordId(discordId)
        val (userGroups, userAces) = try {
            val user = userService.getByDiscordIdLong(id)
            userFivemGroupService.getGroupNamesForUser(user, server) to acesOf(user)
        } catch (e: UserNotFoundException) {
            return ResponseEntity.ok(ResolveGroupResponse(fivemGroupConfigService.resolvePrimaryGroup(emptyList()), emptyList(), emptyList()))
        }

        // The character config already combines player and character rights; null = only player rights.
        val charConfig = charIdentifier?.takeIf { it.isNotBlank() }?.let { charPermissionService.getCharConfig(it, server) }
        val assigned = (charConfig?.groups ?: userGroups).distinct()
        val aces = (charConfig?.aces?.map { AceEntry(it.ace, it.value) } ?: userAces)
            .distinctBy { "${it.ace}|${it.value}" }
        val primary = fivemGroupConfigService.resolvePrimaryGroup(assigned)

        // Default group always included, as in /user-config: te_staff sets principals by diff and would
        // otherwise remove the group.user set there, and a player without assignment would have none at all.
        return ResponseEntity.ok(
            ResolveGroupResponse(group = primary, groups = fivemGroupConfigService.withDefaultGroup(assigned + primary), aces = aces)
        )
    }

    private fun acesOf(user: User): List<AceEntry> =
        userAcePermissionService.getAcesForUser(user).map { AceEntry(it.ace, it.value) }
}
