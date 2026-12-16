package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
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
 * Actions of the update notice: hide it for one version (dashboard) and check now (tab "Betrieb").
 * Owners and admins only, like the settings. Docs: `docs/configuration.md`.
 */
@Controller
@RequestMapping("/settings/update-check")
class UpdateCheckController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val updateCheck: UpdateCheckService,
    private val messages: PanelMessages,
) {
    @PostMapping("/dismiss")
    fun dismiss(@RequestParam version: String, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        updateCheck.dismiss(version, AuditActor.of(webUser))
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
