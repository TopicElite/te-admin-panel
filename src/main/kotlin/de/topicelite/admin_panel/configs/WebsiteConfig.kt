package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.settings.RoadmapSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * Export for a website: the panel writes only `changelog.json` and `roadmap.json` into exactly this
 * folder (`website.data-dir`). Empty or module `changelog` off = no export.
 */
@Component
class WebsiteConfig(
    private val settings: SettingsService,
    private val modules: ModuleService,
) {
    val dataDir: String get() = settings.text(RoadmapSettings.WEBSITE_DATA_DIR).trimEnd('/', '\\')

    fun enabled(): Boolean = modules.isEnabled(PanelModules.CHANGELOG) && dataDir.isNotBlank()
}
