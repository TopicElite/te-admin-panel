package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.configs.GrafanaConfig
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.grafana.GrafanaAccessException
import de.topicelite.admin_panel.services.grafana.GrafanaLogGroupService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.ToolPermissionGroupService
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Grafana-Gruppen (`/admin/grafana-groups`, SCRIPTING-285): Organisation mit gefilterter Loki-Datenquelle je
 * Gruppe, Log-Filter, Zuordnung über Tool-Gruppen mit Vorschau, Dashboards. Recht `canManageGrafana` (nur vom
 * Admin vergeben) oder Administrator. Tiefe: `docs/integrations.md` → "Log groups and the log filter".
 */
@Controller
class GrafanaLogGroupController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val service: GrafanaLogGroupService,
    private val toolPermissionGroupService: ToolPermissionGroupService,
    private val config: GrafanaConfig,
    private val messages: PanelMessages,
) {
    private fun canManage(webUser: WebUser) = webUser.administrator || webUser.permissions.canManageGrafana

    @GetMapping("/admin/grafana-groups")
    fun view(
        @RequestParam(required = false) id: Long?,
        @RequestParam(defaultValue = "false") sync: Boolean,
        model: Model,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION

        val groups = service.list()
        val selected = id?.let { wanted -> groups.firstOrNull { it.id == wanted } }
        model.addAttribute("webUser", webUser)
        model.addAttribute("configured", service.isConfigured())
        model.addAttribute("proxyEnabled", service.proxyEnabled())
        model.addAttribute("proxyFailure", service.proxyFailure())
        model.addAttribute("syncEnabled", service.syncEnabled())
        model.addAttribute("groups", groups)
        model.addAttribute("publicUrl", config.publicUrl)
        model.addAttribute("roles", GrafanaLogGroupService.ROLES)
        if (selected != null) {
            model.addAttribute("detail", service.detail(selected))
            model.addAttribute("choices", service.labelChoices(selected))
            model.addAttribute("toolGroups", toolPermissionGroupService.getAll())
            if (sync) {
                try {
                    model.addAttribute("preview", service.preview(selected.id!!))
                } catch (e: GrafanaAccessException) {
                    model.addAttribute("error", problem(e))
                }
            }
        }
        return "admin/grafana-groups"
    }

    private fun problem(e: GrafanaAccessException): String? = e.problem?.let(messages::get) ?: e.message

    /** Runs [action]; it returns the success text and, for a new group, the group to open next. */
    private fun run(
        id: Long?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
        action: (WebUser) -> Pair<Long?, UiMessage>,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION
        var target = id
        try {
            val (opened, message) = action(webUser)
            if (opened != null) target = opened
            redirectAttributes.addFlashAttribute("success", messages.get(message))
        } catch (e: GrafanaAccessException) {
            redirectAttributes.addFlashAttribute("error", problem(e))
        }
        return if (target != null) "redirect:/admin/grafana-groups?id=$target" else "redirect:/admin/grafana-groups"
    }

    @PostMapping("/admin/grafana-groups")
    fun create(
        @RequestParam name: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(null, authentication, redirectAttributes) { actor ->
        val group = service.create(name, actor.user)
        group.id to UiMessage("grafana-groups.created", group.name)
    }

    @PostMapping("/admin/grafana-groups/{id}/filter")
    fun saveFilter(
        @PathVariable id: Long,
        @RequestParam(required = false) jobs: List<String>?,
        @RequestParam(required = false) categories: List<String>?,
        @RequestParam(required = false) resources: List<String>?,
        @RequestParam(required = false) levels: List<String>?,
        @RequestParam(defaultValue = "") extraJobs: String,
        @RequestParam(defaultValue = "") extraCategories: String,
        @RequestParam(defaultValue = "") extraResources: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes) { actor ->
        service.saveRules(id, jobs.orEmpty() + extraJobs, categories.orEmpty() + extraCategories,
            resources.orEmpty() + extraResources, levels.orEmpty(), actor.user)
        null to UiMessage("grafana-groups.filter-saved")
    }

    @PostMapping("/admin/grafana-groups/{id}/assignment")
    fun saveAssignment(
        @PathVariable id: Long,
        @RequestParam(required = false) toolGroupIds: List<Long>?,
        @RequestParam role: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes) { actor ->
        service.saveAssignment(id, toolGroupIds.orEmpty(), role, actor.user)
        null to UiMessage("grafana-groups.assignment-saved")
    }

    @PostMapping("/admin/grafana-groups/{id}/sync")
    fun applySync(
        @PathVariable id: Long,
        @RequestParam(required = false) add: List<Long>?,
        @RequestParam(required = false) role: List<Long>?,
        @RequestParam(required = false) remove: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes) { actor ->
        null to service.applySync(id, add.orEmpty().toSet(), role.orEmpty().toSet(), remove.orEmpty().toSet(), actor.user)
    }

    @PostMapping("/admin/grafana-groups/{id}/dashboards")
    fun transferDashboards(
        @PathVariable id: Long,
        @RequestParam(required = false) uids: List<String>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes) { actor ->
        null to service.transferDashboards(id, uids.orEmpty(), actor.user)
    }

    @PostMapping("/admin/grafana-groups/{id}/datasource")
    fun repairDatasource(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = run(id, authentication, redirectAttributes) { actor ->
        service.repairDatasource(id, actor.user)
        null to UiMessage("grafana-groups.datasource-repaired")
    }

    @PostMapping("/admin/grafana-groups/{id}/delete")
    fun delete(
        @PathVariable id: Long,
        @RequestParam(required = false) confirmName: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION
        return try {
            redirectAttributes.addFlashAttribute("success", messages.get(service.delete(id, confirmName, webUser.user)))
            "redirect:/admin/grafana-groups"
        } catch (e: GrafanaAccessException) {
            redirectAttributes.addFlashAttribute("error", problem(e))
            "redirect:/admin/grafana-groups?id=$id"
        }
    }
}
