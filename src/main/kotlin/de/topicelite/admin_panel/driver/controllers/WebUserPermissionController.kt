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
 * Rechte eines Teammitglieds (`/webuser/{id}/edit/…`, `/webuser/{id}/char-ic/…`): Panel-Rechte,
 * Tool-Gruppe, Embed-Kanäle, IC-Rechte und IC-Gruppe, IC-Rechte je Charakter. Was Nicht-Admins hier
 * nicht dürfen, steht in `docs/handbook/team.md#panel-permissions` ("Limits").
 * Jede Änderung steht im Protokoll ([RightsAuditTrail]).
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
        // Eigene Rechte ändert nur ein Administrator — sonst gibt sich ein Rechte-Verwalter selbst alles.
        if (!webUser.administrator && id == webUser.id) { return "$redirectUrl?noPermissionForPermissionChange" }

        try {
            val selectedWebUser = webUserService.getById(id)
            if (AdminGrantService.isProtected(selectedWebUser)) { return "$redirectUrl?ownerFromProperties" }
            if (selectedWebUser.administrator && !webUser.administrator) { return "$redirectUrl?noPermissionForPermissionChange" }

            readModuleRights(webUserPermissions, form)
            keepRightsTheEditorMayNotChange(webUserPermissions, selectedWebUser, webUser)
            val rightsBefore = RightsAuditTrail.memberRights(selectedWebUser.permissions)
            // copyFrom statt des gebundenen Objekts: das wäre eine Detached Entity.
            selectedWebUser.permissions.copyFrom(webUserPermissions)
            webUserService.save(selectedWebUser)
            rightsAudit.memberRights(selectedWebUser, rightsBefore, webUser)
            return Flash.success("team.user.flash.permissions-saved", redirectUrl)
        } catch (_: WebUserNotFoundException) {
            return "$redirectUrl?errorPermissionChange"
        }
    }

    /** Rechte der Skript-Module sind keine Spalten, die Spring bindet: aus dem Formular lesen (`docs/modules.md`). */
    private fun readModuleRights(target: WebUserPermissions, form: Map<String, String>) {
        target.moduleRights = mutableSetOf()
        target.allRights = false
        ModuleRegistry.permissions.filter { !it.column && moduleService.isPermissionVisible(it) }
            .forEach { it.set(target, form[it.key] == "true" || form[it.key] == "on") }
    }

    /**
     * Admin-Rechte gibt und nimmt nur ein Admin; Rechte abgeschalteter Module stehen nicht im Formular.
     * Beide behalten den gespeicherten Wert des Ziels.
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
        // Eigene Kanal-Freigaben setzt nur ein Administrator (wie die eigenen Rechte).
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
            // Sonst wirkt die Änderung erst nach einem Rejoin — und wer zwischenzeitlich ohne
            // IC-Recht dasteht, wird vom Negativ-Cache in auth.lua 5 Minuten ausgesperrt.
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
            // Nicht-Admins: keine eigene Gruppe setzen, keine Gruppe eines Admins ändern und keine Gruppe mit
            // Admin-Rechten vergeben oder entziehen — sonst Umweg um edit/permission.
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
     * Eigene IC-Rechte ändert nur ein Admin — auch beim Entfernen, ein entfernter deny-ACE wirkt wie
     * eine Vergabe.
     */
    private fun editsOwnIcRights(webUser: WebUser, id: Long): Boolean = !webUser.administrator && id == webUser.id
}
