package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModule
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.IntegrationCheck
import de.topicelite.admin_panel.settings.IntegrationPanel
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingsRegistry
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/**
 * `/settings/integrations`: one page per [SettingCategory.integration] with its settings, the module
 * switch and the connection test. Values are stored by [SettingsController]. Administrators only.
 * Docs: `docs/integrations.md`.
 */
@Controller
@RequestMapping("/settings/integrations")
class IntegrationController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val settingsService: SettingsService,
    private val moduleService: ModuleService,
    private val settingsTabs: SettingsTabs,
    private val checks: ObjectProvider<IntegrationCheck>,
    private val panels: ObjectProvider<IntegrationPanel>,
    private val messages: PanelMessages,
) {
    data class Row(val category: SettingCategory, val module: PanelModule, val enabled: Boolean, val storedSettings: Int)

    @GetMapping
    fun list(model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        addFrame(model, webUser)
        model.addAttribute("integrations", INTEGRATIONS.map(::row))
        return "settings/integrations"
    }

    @GetMapping("/{slug}")
    fun show(@PathVariable slug: String, model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val category = find(slug) ?: return LIST
        val row = row(category)
        addFrame(model, webUser)
        model.addAttribute("integration", row)
        model.addAttribute("settings", settingsTabs.visibleSettings(category).map(settingsService::view))
        model.addAttribute("testable", checks.toList().any { it.category == category })
        model.addAttribute("blockReason", moduleService.blockReason(row.module)?.let { messages.get(it) })
        if (row.enabled) panels.toList().filter { it.category == category }.forEach { it.addTo(model) }
        return "settings/integration"
    }

    @PostMapping("/{slug}/module")
    fun toggleModule(
        @PathVariable slug: String,
        @RequestParam enabled: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val category = find(slug) ?: return LIST
        val error = moduleService.setEnabled(moduleOf(category).key, enabled, webUser.auditActor)
        if (error != null) redirectAttributes.addFlashAttribute("errors", listOf(messages.get(error)))
        return "redirect:" + settingsTabs.pathOf(category)
    }

    @PostMapping("/{slug}/test")
    fun test(@PathVariable slug: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        administrator(authentication) ?: return NO_PERMISSION
        val category = find(slug) ?: return LIST
        redirectAttributes.addFlashAttribute("checks", checks.toList().filter { it.category == category }.flatMap { it.run() })
        return "redirect:" + settingsTabs.pathOf(category)
    }

    private fun addFrame(model: Model, webUser: WebUser) {
        model.addAttribute("user", webUser)
        model.addAttribute("tabs", settingsTabs.all())
        model.addAttribute("activeTab", SettingsTabs.INTEGRATIONS)
    }

    private fun row(category: SettingCategory): Row {
        val module = moduleOf(category)
        return Row(category, module, moduleService.isEnabled(module), SettingsRegistry.inCategory(category).count(settingsService::isSet))
    }

    private fun administrator(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.administrator }

    private val WebUser.auditActor: String get() = AuditActor.of(this)

    private companion object {
        const val LIST = "redirect:/settings/integrations"
        val INTEGRATIONS = SettingCategory.entries.filter { it.integration && SettingsRegistry.inCategory(it).isNotEmpty() }

        fun find(slug: String): SettingCategory? = INTEGRATIONS.firstOrNull { it.slug == slug }

        /** All settings of an integration belong to the same module (`PanelRegistryTest`). */
        fun moduleOf(category: SettingCategory): PanelModule =
            ModuleRegistry.find(SettingsRegistry.inCategory(category).first().module!!)!!
    }
}
