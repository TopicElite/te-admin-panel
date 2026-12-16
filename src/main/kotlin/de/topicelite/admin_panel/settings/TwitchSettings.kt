package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.modules.PanelModules

/** Twitch integration (Settings → Integrationen → Twitch). Public docs: `docs/integrations.md`. */
object TwitchSettings {
    private val MODULE = PanelModules.TWITCH.key
    private val CATEGORY = SettingCategory.TWITCH

    val CLIENT_ID = SettingKey(
        key = "twitch.client-id",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        applies = Applies.RECONNECT,
    )
    val CLIENT_SECRET = SettingKey(
        key = "twitch.client-secret",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        secret = true,
        applies = Applies.RECONNECT,
    )
    val REFRESH_INTERVAL_SECONDS = SettingKey(
        key = "twitch.refresh-interval-seconds",
        type = SettingType.Number,
        default = 120,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules.within(30..3600),
    )

    val CONNECTION_KEYS: Set<String> = setOf(CLIENT_ID.key, CLIENT_SECRET.key)

    val all: List<SettingKey<*>> = listOf(CLIENT_ID, CLIENT_SECRET, REFRESH_INTERVAL_SECONDS)
}
