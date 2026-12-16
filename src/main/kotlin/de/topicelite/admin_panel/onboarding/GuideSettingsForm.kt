package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.driver.controllers.SettingsTabs
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingView
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * Some fields of one settings tab, rendered with the field fragment of `settings/settings.html` and
 * posted to the tab's own endpoint. [fieldKeys] goes into the form field `fields`, so the endpoint
 * leaves the tab's other fields alone (`SettingsController.SHOWN_FIELDS`).
 */
data class GuideSettingsForm(val category: SettingCategory, val views: List<SettingView>) {
    val tab: String get() = category.slug
    val action: String get() = "/settings/${category.slug}"
    val fieldKeys: String get() = views.joinToString(",") { it.setting.key }
}

@Component
class GuideSettingsForms(private val settings: SettingsService, private val tabs: SettingsTabs) {

    /** The visible fields of [category], limited to [keys] (in that order) when given. */
    fun of(category: SettingCategory, keys: List<String>? = null): GuideSettingsForm {
        val visible = tabs.visibleSettings(category).associateBy { it.key }
        val chosen = keys?.mapNotNull { visible[it] } ?: visible.values.toList()
        return GuideSettingsForm(category, chosen.map(settings::view))
    }
}
