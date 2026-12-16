package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.plane.PlaneMappingForm
import de.topicelite.admin_panel.settings.SettingCategory
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.util.MultiValueMap
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/** Saves the mapping tables of Settings → Integrationen → Plane. Administrators only, module on. */
@Controller
class PlaneMappingController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val moduleService: ModuleService,
    private val form: PlaneMappingForm,
    private val settingsTabs: SettingsTabs,
    private val messages: PanelMessages,
) {
    @PostMapping("/settings/integrations/plane/mappings")
    fun save(
        @RequestParam values: MultiValueMap<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        if (!moduleService.isEnabled(PanelModules.PLANE)) return "redirect:" + settingsTabs.pathOf(SettingCategory.PLANE)
        val error = form.save(values, AuditActor.of(webUser))
        if (error != null) redirectAttributes.addFlashAttribute("errors", listOf(messages.get(error)))
        else redirectAttributes.addFlashAttribute("success", messages.get("plane.mapping.saved"))
        return "redirect:" + settingsTabs.pathOf(SettingCategory.PLANE)
    }
}
