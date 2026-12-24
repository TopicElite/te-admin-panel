package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.update.PanelSelfUpdateService
import de.topicelite.admin_panel.services.update.ResourceUpdateNotices
import de.topicelite.admin_panel.services.update.UpdateCheckService
import de.topicelite.admin_panel.settings.SettingCategory
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/**
 * Actions of the update notice: hide it for one panel version and/or the shown resource updates (dashboard),
 * check now (tab "Betrieb"), install a panel update through the start script (owners only, `PanelSelfUpdateService`).
 * Owners and admins only, like the settings. Docs: `docs/configuration.md`, `docs/installation.md#panel-update`.
 */
@Controller
@RequestMapping("/settings/update-check")
class UpdateCheckController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val updateCheck: UpdateCheckService,
    private val resourceUpdates: ResourceUpdateNotices,
    private val messages: PanelMessages,
    private val selfUpdate: PanelSelfUpdateService,
) {
    @PostMapping("/dismiss")
    fun dismiss(
        @RequestParam(required = false) version: String?,
        @RequestParam(required = false) resources: String?,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val actor = AuditActor.of(webUser)
        if (!version.isNullOrBlank()) updateCheck.dismiss(version, actor)
        if (!resources.isNullOrBlank()) resourceUpdates.dismiss(resources, actor)
        return "redirect:/dashboard"
    }

    @PostMapping("/panel/install")
    fun installPanel(@RequestParam version: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val refusal = selfUpdate.install(version, webUser)
        if (refusal == null) {
            redirectAttributes.addFlashAttribute("success", messages.get("panel-update.started", version))
        } else {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get(refusal)))
        }
        return "redirect:/dashboard"
    }

    @PostMapping("/panel/dismiss-rollback")
    fun dismissRollback(authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        selfUpdate.dismissRollback(webUser)
        return "redirect:/dashboard"
    }

    @PostMapping("/run")
    fun run(authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        if (!updateCheck.status().enabled) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get("settings.update.off")))
        } else if (updateCheck.checkNow()) {
            redirectAttributes.addFlashAttribute("success", messages.get("settings.update.asked"))
        } else {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get("settings.update.too-soon")))
        }
        return "redirect:/settings/${SettingCategory.OPERATIONS.slug}"
    }
}
