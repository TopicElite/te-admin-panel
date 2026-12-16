package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.database.WebUserService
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
 * FiveM-Rechte eines Teammitglieds (`/webuser/{id}/fivem/…`, Reiter `#fivem-perms`). Eigene Rechte
 * ändert nur ein Admin, auch beim Entfernen; dieselbe Regel gilt in [UserFivemRightsController].
 */
@Controller
class WebUserFivemRightsController(
    private val webUserService: WebUserService,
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

    @PostMapping("/webuser/{id}/fivem/groups/add")
    fun addFivemGroup(
        @PathVariable id: Long,
        @RequestParam groupId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, id)?.let { return it }
        return attempt(id, "errorFivemGroup") { edits.addGroup(it, groupId, webUser) }
    }

    @PostMapping("/webuser/{id}/fivem/groups/{groupId}/remove")
    fun removeFivemGroup(
        @PathVariable id: Long,
        @PathVariable groupId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, id)?.let { return it }
        return try {
            edits.removeGroup(webUserService.getById(id).user, groupId, webUser)
            Flash.success("team.user.flash.fivem-rights-changed", fivemPerms(id))
        } catch (e: Exception) {
            e.printStackTrace()
            fivemPerms(id)
        }
    }

    @PostMapping("/webuser/{id}/fivem/aces/add")
    fun addFivemAce(
        @PathVariable id: Long,
        @RequestParam ace: String,
        @RequestParam value: String,
        @RequestParam(required = false) comment: String?,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, id)?.let { return it }
        return attempt(id, "errorFivemAce") { edits.addAce(it, ace, value, comment, webUser) }
    }

    @PostMapping("/webuser/{id}/fivem/aces/{aceId}/remove")
    fun removeFivemAce(
        @PathVariable id: Long,
        @PathVariable aceId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, id)?.let { return it }
        userOrNull(id)?.let {
            edits.removeAce(it, aceId, webUser)
            Flash.success("team.user.flash.fivem-rights-changed")
        }
        return fivemPerms(id)
    }

    @PostMapping("/webuser/{id}/fivem/char-groups/add")
    fun addCharFivemGroup(
        @PathVariable id: Long,
        @RequestParam charId: Int,
        @RequestParam charIdentifier: String,
        @RequestParam groupId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, id)?.let { return it }
        return attempt(id, "errorCharFivemGroup") { edits.addCharGroup(it, charId, charIdentifier, groupId, webUser) }
    }

    @PostMapping("/webuser/{id}/fivem/char-groups/{rid}/remove")
    fun removeCharFivemGroup(
        @PathVariable id: Long,
        @PathVariable rid: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, id)?.let { return it }
        userOrNull(id)?.let {
            edits.removeCharGroup(it, rid, webUser)
            Flash.success("team.user.flash.fivem-rights-changed")
        }
        return fivemPerms(id)
    }

    @PostMapping("/webuser/{id}/fivem/char-aces/add")
    fun addCharFivemAce(
        @PathVariable id: Long,
        @RequestParam charId: Int,
        @RequestParam charIdentifier: String,
        @RequestParam ace: String,
        @RequestParam value: String,
        @RequestParam(required = false) comment: String?,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, id)?.let { return it }
        return attempt(id, "errorCharFivemAce") {
            edits.addCharAce(it, charId, charIdentifier, ace, value, comment, webUser)
        }
    }

    @PostMapping("/webuser/{id}/fivem/char-aces/{aid}/remove")
    fun removeCharFivemAce(
        @PathVariable id: Long,
        @PathVariable aid: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        refusal(webUser, id)?.let { return it }
        userOrNull(id)?.let {
            edits.removeCharAce(it, aid, webUser)
            Flash.success("team.user.flash.fivem-rights-changed")
        }
        return fivemPerms(id)
    }

    /**
     * Back to the tab `#fivem-perms`, with [query] (banner) **before** the fragment — behind `#` it would never
     * reach the server.
     */
    private fun fivemPerms(id: Long, query: String? = null) =
        "redirect:/webuser/$id/view" + (query?.let { "?$it" } ?: "") + "#fivem-perms"

    /** Ohne Recht oder an sich selbst (Nicht-Admin): wohin stattdessen; `null` = erlaubt. */
    private fun refusal(webUser: WebUser, id: Long): String? = when {
        !webUser.permissions.canManageFivemRights -> fivemPerms(id, "NoPermission")
        !webUser.administrator && id == webUser.id -> fivemPerms(id, "noPermissionForPermissionChange")
        else -> null
    }

    private fun userOrNull(id: Long): User? = runCatching { webUserService.getById(id).user }.getOrNull()

    /** Lädt den User des Teammitglieds und führt [change] aus; ein Fehler landet als `?<errorParam>=<Text>` am Redirect. */
    private fun attempt(id: Long, errorParam: String, change: (User) -> Unit): String {
        return try {
            change(webUserService.getById(id).user)
            Flash.success("team.user.flash.fivem-rights-changed", fivemPerms(id))
        } catch (e: Exception) {
            fivemPerms(id, "$errorParam=${FivemRightsEdits.errorQueryValue(e)}")
        }
    }
}
