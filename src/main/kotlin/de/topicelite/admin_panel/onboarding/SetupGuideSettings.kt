package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.SettingType

/**
 * The only two things the guide remembers, stored in `panel_setting` through `SettingsService` (cache,
 * audit log). Deliberately **not** in `SettingsRegistry`: they are no form fields, so no settings tab
 * shows them. The category is required by [SettingKey] but has no effect outside the register.
 */
object SetupGuideSettings {
    private val STEP_KEYS = Regex("[a-z0-9-]+(,[a-z0-9-]+)*")

    /** Comma-separated keys of skipped steps. */
    val SKIPPED = SettingKey(
        key = "onboarding.skipped",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.LOGIN,
        validate = { if (STEP_KEYS.matches(it)) null else UiMessage("setting.rule.step-keys") },
    )

    /** The guide no longer shows up on the dashboard and after the owner's login. */
    val HIDDEN = SettingKey(
        key = "onboarding.hidden",
        type = SettingType.Flag,
        default = false,
        category = SettingCategory.LOGIN,
    )
}
