package de.topicelite.admin_panel.onboarding.steps

import de.topicelite.admin_panel.driver.controllers.SettingsTabs
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleGroup
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModule
import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.onboarding.SetupGuideStep
import de.topicelite.admin_panel.onboarding.StepStatus
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.SettingType
import de.topicelite.admin_panel.settings.SettingsRegistry
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component
import org.springframework.ui.Model

/**
 * One switched-on integration: [configured] once any of its settings is stored, [empty] = the names of its
 * settings without default that are still empty (a hint, some are optional); [path] is its page below "Integrations".
 */
data class IntegrationRow(
    val category: SettingCategory,
    val module: PanelModule,
    val path: String,
    val configured: Boolean,
    val empty: List<UiMessage>,
) {
    /** "Still empty: …", `null` when nothing is. */
    val emptyHint: UiMessage? get() = empty.takeIf { it.isNotEmpty() }?.let { UiMessage("guide.step.integrations.empty", it) }
}

/**
 * Access data of the switched-on integrations (Grafana, Twitch, Plane, CheaterStats): every
 * [SettingCategory.integration] whose module belongs to the group "Operations and integrations" and is on.
 * Integrations of a feature module (Roadmap and website, module Changelog) are feature settings, not
 * access data, and stay out. The step disappears while no such integration is on; all of them are off
 * by default. Done once every one of them has a stored setting: there is no register of required
 * settings, and "Test connection" on the integration page is not stored.
 */
@Component
class IntegrationsStep(
    private val moduleService: ModuleService,
    private val settings: SettingsService,
    private val tabs: SettingsTabs,
) : SetupGuideStep {
    override val key = "integrations"
    override val order = 70
    override val docsLink = GuideDocs.link(key)
    override val fragment = "settings/guide-steps :: integrations"

    override fun applies(): Boolean = rows().isNotEmpty()

    override fun status(): StepStatus {
        val open = rows().filter { !it.configured }
        return if (open.isEmpty()) StepStatus.done(UiMessage("guide.step.integrations.status.done"))
        else StepStatus.open(UiMessage("guide.step.integrations.status.open", open.map { UiMessage(it.category.labelKey) }))
    }

    override fun addTo(model: Model) {
        model.addAttribute("integrations", rows())
    }

    private fun rows(): List<IntegrationRow> = SettingCategory.entries
        .filter { it.integration }
        .mapNotNull { category ->
            val own = SettingsRegistry.inCategory(category)
            val module = own.firstOrNull()?.module?.let(ModuleRegistry::find) ?: return@mapNotNull null
            if (module.group != ModuleGroup.OPERATIONS || !moduleService.isEnabled(module.key)) return@mapNotNull null
            IntegrationRow(category, module, tabs.pathOf(category), own.any(settings::isSet), own.filter(::isEmpty).map { it.labelMessage })
        }

    private fun isEmpty(setting: SettingKey<*>): Boolean =
        setting.default == null && setting.type != SettingType.Flag && !settings.isSet(setting)
}
