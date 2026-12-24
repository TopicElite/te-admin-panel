package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.ServerScope
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.AcePermissionTemplateService
import de.topicelite.admin_panel.services.settings.FivemGroupConfigService
import de.topicelite.admin_panel.services.settings.FivemGroupMirrorService
import de.topicelite.admin_panel.services.settings.PermissionGroupRejected
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.utils.ConfirmName
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

@Controller
class FivemGroupConfigController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fivemGroupConfigService: FivemGroupConfigService,
    private val fivemGroupMirrorService: FivemGroupMirrorService,
    private val fiveMApiService: FiveMApiService,
    private val acePermissionTemplateService: AcePermissionTemplateService,
    private val messages: PanelMessages,
    private val gameServers: GameServerService,
    private val rightsAudit: RightsAuditTrail,
) {

    @GetMapping("/admin/fivem-groups")
    fun listGroups(
        model: Model,
        authentication: Authentication,
        @RequestParam(required = false) selectedGroupId: Long?
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION
        model.addAttribute("webUser", webUser)
        model.addAttribute("canEdit", webUser.permissions.canManageFivemRights)

        val groups = fivemGroupConfigService.getAllGroups()
        model.addAttribute("groups", groups)

        val selectedGroup = if (selectedGroupId != null) {
            fivemGroupConfigService.getGroupById(selectedGroupId)
        } else {
            groups.firstOrNull()
        }
        model.addAttribute("selectedGroup", selectedGroup)

        if (selectedGroup != null) {
            model.addAttribute("groupAces", fivemGroupConfigService.getAcesForGroup(selectedGroup.id!!))
        } else {
            model.addAttribute("groupAces", emptyList<Any>())
        }

        model.addAttribute("allAceTemplates", acePermissionTemplateService.getAll())
        model.addAttribute("scopeServers", gameServers.all())
        model.addAttribute("serverScopes", ServerScope.entries)

        return "admin/fivem-groups"
    }

    @PostMapping("/admin/fivem-groups")
    fun createGroup(
        @RequestParam name: String,
        @RequestParam displayName: String,
        @RequestParam(required = false) parentName: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION

        return try {
            val group = fivemGroupConfigService.createGroup(name, displayName, parentName)
            rightsAudit.fivemGroupCreated(group, webUser)
            fiveMApiService.postSyncGroupParent(group.name, null, fivemGroupConfigService.effectiveParentName(group))
            redirectAttributes.addFlashAttribute("success", messages.get("team.group.created", group.displayName))
            "redirect:/admin/fivem-groups?selectedGroupId=${group.id}"
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", (e as? PermissionGroupRejected)?.problem?.let(messages::get) ?: e.message)
            "redirect:/admin/fivem-groups"
        }
    }

    @PostMapping("/admin/fivem-groups/{id}/update")
    fun updateGroup(
        @PathVariable id: Long,
        @RequestParam displayName: String,
        @RequestParam sortOrder: Int,
        @RequestParam(required = false, defaultValue = "false") isDefault: Boolean,
        @RequestParam(required = false) parentName: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION

        return try {
            val defaultBefore = fivemGroupConfigService.getGroupById(id)?.isDefault ?: false
            val result = fivemGroupConfigService.updateGroup(id, displayName, sortOrder, isDefault, parentName)
            rightsAudit.fivemGroupUpdated(result.group.name, result.oldEffectiveParent, result.newEffectiveParent,
                defaultBefore, result.group.isDefault, webUser)
            fiveMApiService.postSyncGroupPermissions(result.group.name)
            if (result.oldEffectiveParent != result.newEffectiveParent) {
                fiveMApiService.postSyncGroupParent(result.group.name, result.oldEffectiveParent, result.newEffectiveParent)
            }
            redirectAttributes.addFlashAttribute("success", messages.get("team.group.updated", result.group.displayName))
            "redirect:/admin/fivem-groups?selectedGroupId=$id"
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", (e as? PermissionGroupRejected)?.problem?.let(messages::get) ?: e.message)
            "redirect:/admin/fivem-groups?selectedGroupId=$id"
        }
    }

    @PostMapping("/admin/fivem-groups/{id}/delete")
    fun deleteGroup(
        @PathVariable id: Long,
        @RequestParam(required = false) confirmName: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION

        val group = fivemGroupConfigService.getGroupById(id)
            ?: run {
                redirectAttributes.addFlashAttribute("error", messages.get("team.group.not-found"))
                return "redirect:/admin/fivem-groups"
            }
        // Checked against the ACE name: it is unique, while displayName is free text
        // and may repeat.
        if (!ConfirmName.matches(confirmName, group.name)) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.confirm-mismatch", group.name))
            return "redirect:/admin/fivem-groups?selectedGroupId=$id"
        }

        val groupName = group.name
        return try {
            val deletion = fivemGroupConfigService.deleteGroup(id)
            rightsAudit.fivemGroupDeleted(group, deletion.affectedUsers.size, webUser)
            fiveMApiService.postSyncGroupPermissions(groupName)
            // move orphaned child groups live from the deleted group to the default group
            val defaultName = fivemGroupConfigService.defaultGroupName()
            deletion.orphanedChildren.forEach { child ->
                fiveMApiService.postSyncGroupParent(child, groupName, defaultName.takeIf { it != child })
            }
            deletion.affectedUsers.forEach { fivemGroupMirrorService.mirrorUser(it) }
            redirectAttributes.addFlashAttribute(
                "success",
                if (deletion.affectedUsers.isEmpty()) messages.get("team.group.deleted", groupName)
                else messages.get("team.fivem-group.deleted-with-users", groupName, deletion.affectedUsers.size)
            )
            "redirect:/admin/fivem-groups"
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", (e as? PermissionGroupRejected)?.problem?.let(messages::get) ?: e.message)
            "redirect:/admin/fivem-groups?selectedGroupId=$id"
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.fivem-group.delete-failed", e.message.orEmpty()))
            "redirect:/admin/fivem-groups?selectedGroupId=$id"
        }
    }

    @PostMapping("/admin/fivem-groups/{id}/aces")
    fun addAce(
        @PathVariable id: Long,
        @RequestParam ace: String,
        @RequestParam value: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION

        return try {
            val groupAce = fivemGroupConfigService.addAce(id, ace, value)
            rightsAudit.fivemGroupAceAdded(groupAce.group.name, groupAce.ace, groupAce.value, webUser)
            fiveMApiService.postSyncGroupPermissions(groupAce.group.name)
            "redirect:/admin/fivem-groups?selectedGroupId=$id"
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", (e as? PermissionGroupRejected)?.problem?.let(messages::get) ?: e.message)
            "redirect:/admin/fivem-groups?selectedGroupId=$id"
        }
    }

    @PostMapping("/admin/fivem-groups/{groupId}/aces/{aceId}/delete")
    fun deleteAce(
        @PathVariable groupId: Long,
        @PathVariable aceId: Long,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION

        val redirectUrl = "redirect:/admin/fivem-groups?selectedGroupId=$groupId"
        val groupName = fivemGroupConfigService.getGroupById(groupId)?.name ?: return redirectUrl
        // Only an ACE of this group — otherwise the route deletes a foreign entry and syncs the wrong
        // group; the removed ACE would then stay active in FiveM.
        val removed = fivemGroupConfigService.getAcesForGroup(groupId).firstOrNull { it.id == aceId } ?: return redirectUrl
        fivemGroupConfigService.removeAce(aceId)
        rightsAudit.fivemGroupAceRemoved(groupName, removed.ace, removed.value, webUser)
        fiveMApiService.postSyncGroupPermissions(groupName)
        return redirectUrl
    }
}
