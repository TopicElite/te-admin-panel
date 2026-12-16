package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.modules.PanelModules

/**
 * Access to CheaterStats (Settings → Integrationen → CheaterStats). Budgets, policies and the auto-ban
 * switch stay on `/admin/config/cheaterstats`. Public docs: `docs/integrations.md`.
 */
object CheaterStatsSettings {
    private val MODULE = PanelModules.CHEATERSTATS.key
    private val CATEGORY = SettingCategory.CHEATERSTATS

    val API_TOKEN = SettingKey(
        key = "cheaterstats.api-token",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        secret = true,
    )
    val BASE_URL = SettingKey(
        key = "cheaterstats.base-url",
        type = SettingType.Text,
        default = "https://apiv2.cheaterstats.cc/v2",
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules::httpUrl,
    )

    val all: List<SettingKey<*>> = listOf(API_TOKEN, BASE_URL)
}
