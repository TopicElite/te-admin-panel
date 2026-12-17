package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.services.EmbedBuilderService
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.exceptions.WebUserNotFoundException
import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.services.database.EmbedChannelPermissionService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.AdminGrantService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.CharPermissionService
import de.topicelite.admin_panel.services.settings.FivemGroupMirrorService
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.services.settings.ToolPermissionGroupService
import de.topicelite.admin_panel.services.settings.UserAcePermissionService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam

/**
 * Rights of a team member (`/webuser/{id}/edit/…`, `/webuser/{id}/char-ic/…`): panel rights,
 * tool group, embed channels, IC rights and IC group, IC rights per character. What non-admins may
 * not do here is listed in `docs/handbook/team.md#panel-permissions` ("Limits").
 * Every change is logged ([RightsAuditTrail]).
 */
@Controller
class WebUserPermissionController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val webUserService: WebUserService,
    private val icPermissionGroupService: IcPermissionGroupService,
    private val toolPermissionGroupService: ToolPermissionGroupService,
    private val charPermissionService: CharPermissionService,
    private val embedBuilderService: EmbedBuilderService,
    private val embedChannelPermissionService: EmbedChannelPermissionService,
    private val moduleService: ModuleService,
    private val rightsAudit: RightsAuditTrail,
    userFivemGroupService: UserFivemGroupService,
    userAcePermissionService: UserAcePermissionService,
    fivemGroupMirrorService: FivemGroupMirrorService,
    fiveMApiService: FiveMApiService,
    fiveMUserService: FiveMUserService,
) {
    private val fivemRights = FivemRightsEdits(
        userFivemGroupService, userAcePermissionService, charPermissionService,
        fivemGroupMirrorService, fiveMApiService, fiveMUserService, rightsAudit,
    )

    @PostMapping("/webuser/{id}/edit/permission")
    fun webUserPermissionEdit(
        webUserPermissions: WebUserPermissions,
        @RequestParam form: Map<String, String>,
        authentication: Authentication,
        @PathVariable id: Long,
    ): String {
        val redirectUrl = view(id)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePermission) { return "$redirectUrl?noPermissionForPermissionChange" }
        // Only an administrator changes their own rights — otherwise a rights manager could grant themselves everything.
        if (!webUser.administrator && id == webUser.id) { return "$redirectUrl?noPermissionForPermissionChange" }

        try {
            val selectedWebUser = webUserService.getById(id)
            if (AdminGrantService.isProtected(selectedWebUser)) { return "$redirectUrl?ownerFromProperties" }
            if (selectedWebUser.administrator && !webUser.administrator) { return "$redirectUrl?noPermissionForPermissionChange" }

            readModuleRights(webUserPermissions, form)
            keepRightsTheEditorMayNotChange(webUserPermissions, selectedWebUser, webUser)
            val rightsBefore = RightsAuditTrail.memberRights(selectedWebUser.permissions)
            // copyFrom instead of the bound object: that would be a detached entity.
            selectedWebUser.permissions.copyFrom(webUserPermissions)
            webUserService.save(selectedWebUser)
            rightsAudit.memberRights(selectedWebUser, rightsBefore, webUser)
            return Flash.success("team.user.flash.permissions-saved", redirectUrl)
        } catch (_: WebUserNotFoundException) {
            return "$redirectUrl?errorPermissionChange"
        }
    }

    /** Script module rights are not columns Spring binds: read them from the form (`docs/modules.md`). */
    private fun readModuleRights(target: WebUserPermissions, form: Map<String, String>) {
        target.moduleRights = mutableSetOf()
        target.allRights = false
        ModuleRegistry.permissions.filter { !it.column && moduleService.isPermissionVisible(it) }
            .forEach { it.set(target, form[it.key] == "true" || form[it.key] == "on") }
    }

    /**
     * Only an admin grants and revokes admin rights; rights of disabled modules are not in the form.
     * Both keep the target's stored value.
     */
    private fun keepRightsTheEditorMayNotChange(target: WebUserPermissions, selectedWebUser: WebUser, editor: WebUser) {
        if (!editor.administrator) {
            RightGrantRules.adminOnlyPermissions.forEach { it.set(target, it.get(selectedWebUser.permissions)) }
        }
        ModuleRegistry.permissions.filterNot { moduleService.isPermissionVisible(it) }
            .forEach { it.set(target, it.get(selectedWebUser.permissions)) }
    }

    @PostMapping("/webuser/{id}/edit/embed-channels")
    fun editEmbedChannels(
        @PathVariable id: Long,
        @RequestParam(required = false) channelIds: List<Long>?,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val redirectUrl = view(id)
        if (!webUser.permissions.canChangePermission && !webUser.administrator) {
            return "$redirectUrl?noPermissionForPermissionChange"
        }
        // Only an administrator sets their own channel permissions (like their own rights).
        if (!webUser.administrator && id == webUser.id) return "$redirectUrl?noPermissionForPermissionChange"
        val selectedWebUser = runCatching { webUserService.getById(id) }.getOrNull()
            ?: return "$redirectUrl?errorPermissionChange"
        val guildChannelMap = embedBuilderService.getGuildTextChannels().associate { it.id to it.name.removePrefix("#") }
        embedChannelPermissionService.setChannelsForUser(selectedWebUser, channelIds ?: emptyList(), guildChannelMap)
        return Flash.success("team.user.flash.embed-channels-saved", redirectUrl)
    }

    @PostMapping("/webuser/{id}/edit/ic-permissions")
    fun icPermissionsEdit(
        icPermissions: IcPermissions,
        @PathVariable id: Long,
        authentication: Authentication
    ): String {
        val redirectUrl = view(id)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageIcRights) return "$redirectUrl?noPermissionForIcPermissions"
        if (editsOwnIcRights(webUser, id)) return "$redirectUrl?noPermissionForIcPermissions"

        return try {
            val selectedWebUser = webUserService.getById(id)
            val rightsBefore = RightsAuditTrail.icRights(selectedWebUser.icPermissions)
            if (selectedWebUser.icPermissions == null) selectedWebUser.icPermissions = IcPermissions()
            selectedWebUser.icPermissions!!.copyFrom(icPermissions)
            webUserService.save(selectedWebUser)
            rightsAudit.memberIcRights(selectedWebUser, rightsBefore, webUser)
            // Otherwise the change applies only after a rejoin — and anyone briefly without an
            // IC right is locked out for 5 minutes by the negative cache in auth.lua.
            DiscordId.orNull(selectedWebUser.user.discordIdLong)?.let { icPermissionGroupService.refreshOnlinePlayer(it) }
            Flash.success("team.user.flash.ic-saved", redirectUrl)
        } catch (_: WebUserNotFoundException) {
            "$redirectUrl?errorIcPermissions"
        }
    }

    @PostMapping("/webuser/{id}/edit/ic-group")
    fun icGroupEdit(
        @PathVariable id: Long,
        @RequestParam(required = false) groupId: Long?,
        authentication: Authentication,
    ): String {
        val redirectUrl = view(id)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageIcRights) return "$redirectUrl?noPermissionForIcGroup"
        if (editsOwnIcRights(webUser, id)) return "$redirectUrl?noPermissionForIcPermissions"

        return try {
            val selectedWebUser = webUserService.getById(id)
            val groupBefore = selectedWebUser.icPermissionGroup
            selectedWebUser.icPermissionGroup = if (groupId != null) icPermissionGroupService.getById(groupId) else null
            webUserService.save(selectedWebUser)
            rightsAudit.memberIcGroup(selectedWebUser, groupBefore, selectedWebUser.icPermissionGroup, webUser)
            DiscordId.orNull(selectedWebUser.user.discordIdLong)?.let { icPermissionGroupService.refreshOnlinePlayer(it) }
            Flash.success("team.user.flash.ic-group-saved", redirectUrl)
        } catch (_: WebUserNotFoundException) {
            "$redirectUrl?errorIcGroup"
        }
    }

    @PostMapping("/webuser/{id}/edit/tool-group")
    fun toolGroupEdit(
        @PathVariable id: Long,
        @RequestParam(required = false) groupId: Long?,
        authentication: Authentication,
    ): String {
        val redirectUrl = view(id)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePermission) return "$redirectUrl?noPermissionForToolGroup"

        return try {
            val selectedWebUser = webUserService.getById(id)
            val newGroup = if (groupId != null) toolPermissionGroupService.getById(groupId) else null
            // Non-admins: no setting their own group, no changing an admin's group and no granting or revoking
            // a group with admin rights — otherwise a detour around edit/permission.
            if (!webUser.administrator) {
                val changesAdminOnly = newGroup?.id != selectedWebUser.toolPermissionGroup?.id &&
                    (RightGrantRules.grantsAdminOnly(newGroup) || RightGrantRules.grantsAdminOnly(selectedWebUser.toolPermissionGroup))
                if (id == webUser.id || selectedWebUser.administrator || changesAdminOnly) return "$redirectUrl?noPermissionForPermissionChange"
            }
            val groupBefore = selectedWebUser.toolPermissionGroup
            selectedWebUser.toolPermissionGroup = newGroup
            webUserService.save(selectedWebUser)
            rightsAudit.memberToolGroup(selectedWebUser, groupBefore, newGroup, webUser)
            Flash.success("team.user.flash.tool-group-saved", redirectUrl)
        } catch (_: WebUserNotFoundException) {
            "$redirectUrl?errorToolGroup"
        }
    }

    @PostMapping("/webuser/{id}/char-ic/set-group")
    fun setCharIcGroup(
        @PathVariable id: Long,
        @RequestParam charId: Int,
        @RequestParam charIdentifier: String,
        @RequestParam(required = false) groupId: Long?,
        authentication: Authentication,
    ): String {
        val redirectUrl = view(id)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageIcRights) return "$redirectUrl?NoPermission"
        if (editsOwnIcRights(webUser, id)) return "$redirectUrl?noPermissionForIcPermissions"

        return try {
            val selectedWebUser = webUserService.getById(id)
            if (!fivemRights.isCharOf(selectedWebUser.user, charIdentifier)) return "$redirectUrl?errorCharIcGroup"
            val groupBefore = charPermissionService.getIcPermissionForChar(selectedWebUser.user, charId)?.icPermissionGroup
            val saved = charPermissionService.setCharIcGroup(selectedWebUser.user, charId, charIdentifier, groupId, webUser)
            rightsAudit.charIcGroup(selectedWebUser.user, charIdentifier, groupBefore, saved.icPermissionGroup, webUser)
            redirectUrl
        } catch (_: WebUserNotFoundException) {
            "$redirectUrl?errorCharIcGroup"
        }
    }

    @PostMapping("/webuser/{id}/char-ic/edit-perms")
    fun editCharIcPermissions(
        icPermissions: IcPermissions,
        @PathVariable id: Long,
        @RequestParam charId: Int,
        @RequestParam charIdentifier: String,
        authentication: Authentication,
    ): String {
        val redirectUrl = view(id)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageIcRights) return "$redirectUrl?NoPermission"
        if (editsOwnIcRights(webUser, id)) return "$redirectUrl?noPermissionForIcPermissions"

        return try {
            val selectedWebUser = webUserService.getById(id)
            if (!fivemRights.isCharOf(selectedWebUser.user, charIdentifier)) return "$redirectUrl?errorCharIcPerms"
            val rightsBefore = RightsAuditTrail.icRights(charPermissionService.getIcPermissionForChar(selectedWebUser.user, charId)?.icPermissions)
            val saved = charPermissionService.updateCharIcPermissions(selectedWebUser.user, charId, charIdentifier, icPermissions, webUser)
            rightsAudit.charIcRights(selectedWebUser.user, charIdentifier, rightsBefore, saved.icPermissions, webUser)
            DiscordId.orNull(selectedWebUser.user.discordIdLong)?.let { icPermissionGroupService.refreshOnlinePlayer(it) }
            redirectUrl
        } catch (_: WebUserNotFoundException) {
            "$redirectUrl?errorCharIcPerms"
        }
    }

    private fun view(id: Long) = "redirect:/webuser/$id/view"

    /**
     * Only an admin changes their own IC rights — removal included, since a removed deny ACE acts like
     * a grant.
     */
    private fun editsOwnIcRights(webUser: WebUser, id: Long): Boolean = !webUser.administrator && id == webUser.id
}
