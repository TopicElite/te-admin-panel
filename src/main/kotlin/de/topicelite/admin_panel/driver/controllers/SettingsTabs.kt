package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.SettingType
import de.topicelite.admin_panel.settings.SettingsRegistry
import org.springframework.stereotype.Component

/** Tabs of the settings area: the setup guide, one per category with visible settings, plus the pages of their own. */
@Component
class SettingsTabs(private val moduleService: ModuleService) {

    /** One tab; its text is the message `settings.tab.<slug>`. */
    data class Tab(val slug: String) {
        val labelKey: String get() = "settings.tab.$slug"
    }

    fun all(): List<Tab> =
        listOf(Tab(GUIDE)) +
            SettingCategory.entries.filter { !it.integration && visibleSettings(it).isNotEmpty() }.map { Tab(it.slug) } +
            Tab(SERVERS) + Tab(INTEGRATIONS) + Tab(MODULES) + Tab(LOG)

    /** Form fields of [category]: the module is on (or there is none); uploaded files have their own forms. */
    fun visibleSettings(category: SettingCategory): List<SettingKey<*>> =
        SettingsRegistry.inCategory(category)
            .filter { it.module == null || moduleService.isEnabled(it.module) }
            .filter { it.type != SettingType.StoredFile }

    /** Page that shows [category]: its tab, or its page below "Integrationen". */
    fun pathOf(category: SettingCategory): String =
        if (category.integration) "/settings/$INTEGRATIONS/${category.slug}" else "/settings/${category.slug}"

    companion object {
        /** The setup guide (`SetupGuideController`), first so `/settings` beginners see it. */
        const val GUIDE = "guide"
        const val INTEGRATIONS = "integrations"
        const val SERVERS = "servers"
        const val MODULES = "modules"
        const val LOG = "log"
    }
}
