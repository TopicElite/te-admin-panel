package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.CharPermissionService
import de.topicelite.admin_panel.services.settings.FivemGroupMirrorService
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.services.settings.UserAcePermissionService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam

/**
 * FiveM-Rechte in der Akte eines Spielers (`/user/{discordIdLong}/fivem/…`, Reiter `#fivem-perms`).
 * Eigene Rechte ändert nur ein Admin, auch beim Entfernen — ein entfernter deny-ACE wirkt wie eine
 * Vergabe. Dieselbe Regel gilt in [WebUserFivemRightsController].
 */
@Controller
class UserFivemRightsController(
    private val userService: UserService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    userFivemGroupService: UserFivemGroupService,
    userAcePermissionService: UserAcePermissionService,
    charPermissionService: CharPermissionService,
    fivemGroupMirrorService: FivemGroupMirrorService,
    fiveMApiService: FiveMApiService,
    fiveMUserService: FiveMUserService,
    rightsAudit: RightsAuditTrail,
) {
    private val edits = FivemRightsEdits(
        userFivemGroupService, userAcePermissionService, charPermissionService,
        fivemGroupMirrorService, fiveMApiService, fiveMUserService, rightsAudit,
    )

    @PostMapping("/user/{discordIdLong}/fivem/groups/add")
    fun addFivemGroup(
        @PathVariable discordIdLong: Long,
        @RequestParam groupId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, discordIdLong)?.let { return it }
        return attempt(discordIdLong, "errorFivemGroup") { edits.addGroup(it, groupId, webUser) }
    }

    @PostMapping("/user/{discordIdLong}/fivem/groups/{groupId}/remove")
    fun removeFivemGroup(
        @PathVariable discordIdLong: Long,
        @PathVariable groupId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, discordIdLong)?.let { return it }
        return try {
            edits.removeGroup(userService.getByDiscordIdLong(accountOrNotFound(discordIdLong)), groupId, webUser)
            Flash.success("team.user.flash.fivem-rights-changed", fivemPerms(discordIdLong))
        } catch (e: Exception) {
            e.printStackTrace()
            fivemPerms(discordIdLong)
        }
    }

    @PostMapping("/user/{discordIdLong}/fivem/aces/add")
    fun addFivemAce(
        @PathVariable discordIdLong: Long,
        @RequestParam ace: String,
        @RequestParam value: String,
        @RequestParam(required = false) comment: String?,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, discordIdLong)?.let { return it }
        return attempt(discordIdLong, "errorFivemAce") { edits.addAce(it, ace, value, comment, webUser) }
    }

    @PostMapping("/user/{discordIdLong}/fivem/aces/{aceId}/remove")
    fun removeFivemAce(
        @PathVariable discordIdLong: Long,
        @PathVariable aceId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, discordIdLong)?.let { return it }
        userOrNull(discordIdLong)?.let {
            edits.removeAce(it, aceId, webUser)
            Flash.success("team.user.flash.fivem-rights-changed")
        }
        return fivemPerms(discordIdLong)
    }

    @PostMapping("/user/{discordIdLong}/fivem/char-groups/add")
    fun addCharFivemGroup(
        @PathVariable discordIdLong: Long,
        @RequestParam charId: Int,
        @RequestParam charIdentifier: String,
        @RequestParam groupId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, discordIdLong)?.let { return it }
        return attempt(discordIdLong, "errorCharFivemGroup") {
            edits.addCharGroup(it, charId, charIdentifier, groupId, webUser)
        }
    }

    @PostMapping("/user/{discordIdLong}/fivem/char-groups/{id}/remove")
    fun removeCharFivemGroup(
        @PathVariable discordIdLong: Long,
        @PathVariable id: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, discordIdLong)?.let { return it }
        userOrNull(discordIdLong)?.let {
            edits.removeCharGroup(it, id, webUser)
            Flash.success("team.user.flash.fivem-rights-changed")
        }
        return fivemPerms(discordIdLong)
    }

    @PostMapping("/user/{discordIdLong}/fivem/char-aces/add")
    fun addCharFivemAce(
        @PathVariable discordIdLong: Long,
        @RequestParam charId: Int,
        @RequestParam charIdentifier: String,
        @RequestParam ace: String,
        @RequestParam value: String,
        @RequestParam(required = false) comment: String?,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, discordIdLong)?.let { return it }
        return attempt(discordIdLong, "errorCharFivemAce") {
            edits.addCharAce(it, charId, charIdentifier, ace, value, comment, webUser)
        }
    }

    @PostMapping("/user/{discordIdLong}/fivem/char-aces/{id}/remove")
    fun removeCharFivemAce(
        @PathVariable discordIdLong: Long,
        @PathVariable id: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, discordIdLong)?.let { return it }
        userOrNull(discordIdLong)?.let {
            edits.removeCharAce(it, id, webUser)
            Flash.success("team.user.flash.fivem-rights-changed")
        }
        return fivemPerms(discordIdLong)
    }

    /**
     * Back to the tab `#fivem-perms`, with [query] (banner) **before** the fragment — behind `#` it would never
     * reach the server.
     */
    private fun fivemPerms(discordIdLong: Long, query: String? = null) =
        "redirect:/user/$discordIdLong/view" + (query?.let { "?$it" } ?: "") + "#fivem-perms"

    /** Ohne Recht oder an der eigenen Akte (Nicht-Admin): wohin stattdessen; `null` = erlaubt. */
    private fun refusal(webUser: WebUser, discordIdLong: Long): String? = when {
        !webUser.permissions.canManageFivemRights -> fivemPerms(discordIdLong, "NoPermission")
        !webUser.administrator && discordIdLong == webUser.user.discordIdLong ->
            fivemPerms(discordIdLong, "noPermissionForOwnFivemRights")
        else -> null
    }

    private fun userOrNull(discordIdLong: Long): User? =
        runCatching { userService.getByDiscordIdLong(accountOrNotFound(discordIdLong)) }.getOrNull()

    /** Lädt den User und führt [change] aus; ein Fehler landet als `?<errorParam>=<Text>` am Redirect. */
    private fun attempt(discordIdLong: Long, errorParam: String, change: (User) -> Unit): String {
        return try {
            change(userService.getByDiscordIdLong(accountOrNotFound(discordIdLong)))
            Flash.success("team.user.flash.fivem-rights-changed", fivemPerms(discordIdLong))
        } catch (e: Exception) {
            fivemPerms(discordIdLong, "$errorParam=${FivemRightsEdits.errorQueryValue(e)}")
        }
    }
}
