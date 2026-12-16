package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.grafana.GrafanaAccessException
import de.topicelite.admin_panel.services.grafana.GrafanaAccessService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

@Controller
class GrafanaAccessController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val webUserService: WebUserService,
    private val grafanaAccessService: GrafanaAccessService,
    private val messages: PanelMessages,
) {

    private fun run(
        id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
        success: String,
        action: (actor: WebUser, discordId: DiscordId) -> Unit,
    ): String {
        val redirect = "redirect:/webuser/$id/view"
        redirectAttributes.addFlashAttribute("openGrafanaTab", true)
        val actor = discordOAuth2Service.getWebUser(authentication)
        if (!actor.administrator && !actor.permissions.canManageGrafana) {
            redirectAttributes.addFlashAttribute("grafanaError", messages.get("team.grafana.no-right"))
            return redirect
        }
        val target = runCatching { webUserService.getById(id) }.getOrNull()
        if (target == null) {
            redirectAttributes.addFlashAttribute("grafanaError", messages.get("team.user.not-found"))
            return redirect
        }
        if (target.administrator && !actor.administrator) {
            redirectAttributes.addFlashAttribute("grafanaError", messages.get("team.grafana.admin-only"))
            return redirect
        }
        val discordId = DiscordId.orNull(target.user.discordIdLong)
        if (discordId == null) {
            redirectAttributes.addFlashAttribute("grafanaError", messages.get("team.grafana.error.no-discord-id"))
            return redirect
        }
        try {
            action(actor, discordId)
            redirectAttributes.addFlashAttribute("grafanaSuccess", success)
        } catch (e: GrafanaAccessException) {
            redirectAttributes.addFlashAttribute("grafanaError", e.problem?.let(messages::get) ?: e.message)
        }
        return redirect
    }

    @PostMapping("/webuser/{id}/grafana/create")
    fun create(
        @PathVariable id: Long,
        @RequestParam login: String,
        @RequestParam name: String,
        @RequestParam orgId: Long,
        @RequestParam role: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes, messages.get("team.grafana.created")) { actor, discordId ->
        grafanaAccessService.create(discordId, login, name, orgId, role, actor.user)
    }

    @PostMapping("/webuser/{id}/grafana/org/add")
    fun addOrg(
        @PathVariable id: Long,
        @RequestParam orgId: Long,
        @RequestParam role: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes, messages.get("team.grafana.org-added")) { actor, discordId ->
        grafanaAccessService.addOrg(discordId, orgId, role, actor.user)
    }

    @PostMapping("/webuser/{id}/grafana/org/{orgId}/role")
    fun setRole(
        @PathVariable id: Long,
        @PathVariable orgId: Long,
        @RequestParam role: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes, messages.get("team.grafana.role-changed")) { actor, discordId ->
        grafanaAccessService.setRole(discordId, orgId, role, actor.user)
    }

    @PostMapping("/webuser/{id}/grafana/org/{orgId}/remove")
    fun removeOrg(
        @PathVariable id: Long,
        @PathVariable orgId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes, messages.get("team.grafana.org-removed")) { actor, discordId ->
        grafanaAccessService.removeOrg(discordId, orgId, actor.user)
    }

    @PostMapping("/webuser/{id}/grafana/disable")
    fun disable(
        @PathVariable id: Long,
        @RequestParam disabled: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes, messages.get(if (disabled) "team.grafana.disabled" else "team.grafana.enabled")) { actor, discordId ->
        grafanaAccessService.setDisabled(discordId, disabled, actor.user)
    }

    @PostMapping("/webuser/{id}/grafana/delete")
    fun delete(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes, messages.get("team.grafana.deleted")) { actor, discordId ->
        grafanaAccessService.delete(discordId, actor.user)
    }
}
