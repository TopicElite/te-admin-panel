package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelPermissions
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.PermissionGroupRejected
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.services.settings.ToolPermissionGroupService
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
class ToolPermissionGroupController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val toolPermissionGroupService: ToolPermissionGroupService,
    private val moduleService: ModuleService,
    private val messages: PanelMessages,
    private val rightsAudit: RightsAuditTrail,
) {

    @GetMapping("/admin/tool-groups")
    fun list(
        model: Model,
        authentication: Authentication,
        @RequestParam(required = false) selectedId: Long?
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePermission) return NO_PERMISSION

        val groups = toolPermissionGroupService.getAll()
        val selected = if (selectedId != null) toolPermissionGroupService.getById(selectedId)
                       else groups.firstOrNull()

        model.addAttribute("webUser", webUser)
        model.addAttribute("canEdit", webUser.permissions.canChangePermission)
        model.addAttribute("groups", groups)
        model.addAttribute("selectedGroup", selected)
        model.addAttribute("selectedGroupMembers", selected?.id?.let(toolPermissionGroupService::countMembers) ?: 0L)
        model.addAttribute("permissionSections", PanelPermissions.sections(moduleService.visiblePermissions()))

        return "admin/tool-groups"
    }

    @PostMapping("/admin/tool-groups")
    fun create(
        @RequestParam name: String,
        @RequestParam(defaultValue = "#818cf8") color: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePermission) return NO_PERMISSION

        return try {
            val group = toolPermissionGroupService.create(name, color)
            rightsAudit.toolGroupCreated(group, webUser)
            redirectAttributes.addFlashAttribute("success", messages.get("team.group.created", group.name))
            "redirect:/admin/tool-groups?selectedId=${group.id}"
        } catch (e: PermissionGroupRejected) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.problem))
            "redirect:/admin/tool-groups"
        }
    }

    /**
     * Speichert Name, Farbe und alle Rechte des Registers ([PanelPermissions]). Formularfelder heißen wie
     * die Rechte; eine fehlende Checkbox = nicht gesetzt. Rechte abgeschalteter Module stehen nicht im
     * Formular und behalten ihren Wert, ebenso Admin-Rechte, wenn kein Admin speichert.
     */
    @PostMapping("/admin/tool-groups/{id}/save")
    fun saveGroup(
        @PathVariable id: Long,
        @RequestParam name: String,
        @RequestParam(defaultValue = "#818cf8") color: String,
        @RequestParam form: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePermission) return NO_PERMISSION

        val group = toolPermissionGroupService.getById(id)
            ?: return "redirect:/admin/tool-groups"

        // Die eigene Gruppe ändert nur ein Administrator — sonst gibt sich ein Rechte-Verwalter über sie selbst alles.
        if (!webUser.administrator && webUser.toolPermissionGroup?.id == id) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.tool-group.own-group"))
            return "redirect:/admin/tool-groups?selectedId=$id"
        }

        val nameBefore = group.name
        val rightsBefore = RightsAuditTrail.toolGroupRights(group)
        group.name = name.trim()
        group.color = color
        var adminOnlyIgnored = false
        ModuleRegistry.permissions.filter { moduleService.isPermissionVisible(it) }.forEach { permission ->
            val requested = form[permission.key].let { it == "true" || it == "on" }
            // Admin-Rechte bleiben für Nicht-Admins auf dem gespeicherten Wert — über den Gruppeninhalt
            // ließe sich sonst vergeben, was edit/permission verweigert.
            if (permission.adminOnly && !webUser.administrator) {
                if (requested != permission.getIn(group)) adminOnlyIgnored = true
                return@forEach
            }
            permission.setIn(group, requested)
        }

        toolPermissionGroupService.save(group)
        rightsAudit.toolGroupSaved(group, nameBefore, rightsBefore, webUser)
        redirectAttributes.addFlashAttribute("success", messages.get("team.group.saved", group.name))
        if (adminOnlyIgnored) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.tool-group.admin-rights-ignored",
                ModuleRegistry.adminOnlyPermissions.map { it.labelMessage }))
        }
        return "redirect:/admin/tool-groups?selectedId=$id"
    }

    @PostMapping("/admin/tool-groups/{id}/delete")
    fun delete(
        @PathVariable id: Long,
        @RequestParam(required = false) confirmName: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePermission) return NO_PERMISSION

        val group = toolPermissionGroupService.getById(id)
            ?: run {
                redirectAttributes.addFlashAttribute("error", messages.get("team.group.not-found"))
                return "redirect:/admin/tool-groups"
            }
        // Löschen entzieht allen Mitgliedern die Gruppenrechte — bei Admin-Rechten also nur durch einen Admin.
        if (!webUser.administrator && RightGrantRules.grantsAdminOnly(group)) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.tool-group.delete-admin-only"))
            return "redirect:/admin/tool-groups?selectedId=$id"
        }
        if (!ConfirmName.matches(confirmName, group.name)) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.confirm-mismatch", group.name))
            return "redirect:/admin/tool-groups?selectedId=$id"
        }

        val members = toolPermissionGroupService.delete(id)
        rightsAudit.toolGroupDeleted(group, members, webUser)
        redirectAttributes.addFlashAttribute("success", messages.get("team.group.deleted", group.name))
        return "redirect:/admin/tool-groups"
    }
}
