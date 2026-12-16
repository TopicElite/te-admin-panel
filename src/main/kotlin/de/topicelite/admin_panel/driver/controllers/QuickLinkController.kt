package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.QuickLinkRejected
import de.topicelite.admin_panel.services.settings.QuickLinkService
import de.topicelite.admin_panel.services.settings.ToolPermissionGroupService
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

@Controller
class QuickLinkController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val quickLinkService: QuickLinkService,
    private val toolPermissionGroupService: ToolPermissionGroupService,
    private val messages: PanelMessages,
) {
    private fun canManage(webUser: WebUser) = webUser.administrator || webUser.permissions.canManageQuickLinks

    @GetMapping("/admin/quicklinks")
    fun view(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION

        model.addAttribute("webUser", webUser)
        model.addAttribute("links", quickLinkService.getAll())
        model.addAttribute("groups", toolPermissionGroupService.getAll())
        return "admin/quicklinks"
    }

    @PostMapping("/admin/quicklinks")
    fun create(
        @RequestParam label: String,
        @RequestParam url: String,
        @RequestParam(defaultValue = "") icon: String,
        @RequestParam(defaultValue = "0") sortOrder: Int,
        @RequestParam(defaultValue = "false") visibleToAll: Boolean,
        @RequestParam(required = false) groupIds: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = save(null, label, url, icon, sortOrder, visibleToAll, groupIds, authentication, redirectAttributes)

    @PostMapping("/admin/quicklinks/{id}")
    fun update(
        @PathVariable id: Long,
        @RequestParam label: String,
        @RequestParam url: String,
        @RequestParam(defaultValue = "") icon: String,
        @RequestParam(defaultValue = "0") sortOrder: Int,
        @RequestParam(defaultValue = "false") visibleToAll: Boolean,
        @RequestParam(required = false) groupIds: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = save(id, label, url, icon, sortOrder, visibleToAll, groupIds, authentication, redirectAttributes)

    @PostMapping("/admin/quicklinks/{id}/delete")
    fun delete(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION

        quickLinkService.delete(id)
        redirectAttributes.addFlashAttribute("success", messages.get("team.quicklinks.deleted"))
        return "redirect:/admin/quicklinks"
    }

    private fun save(
        id: Long?,
        label: String,
        url: String,
        icon: String,
        sortOrder: Int,
        visibleToAll: Boolean,
        groupIds: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION

        try {
            val link = quickLinkService.save(id, label, url, icon, sortOrder, visibleToAll, groupIds.orEmpty())
            redirectAttributes.addFlashAttribute("success", messages.get("team.quicklinks.saved", link.label))
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", (e as? QuickLinkRejected)?.problem?.let(messages::get) ?: e.message)
        }
        return "redirect:/admin/quicklinks"
    }
}
