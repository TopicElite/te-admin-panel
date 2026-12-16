package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.PanelModules

/**
 * Grafana integration (Settings → Integrationen → Grafana). Read through `configs/GrafanaConfig`.
 * Public docs: `docs/integrations.md`.
 */
object GrafanaSettings {
    private val MODULE = PanelModules.GRAFANA.key
    private val CATEGORY = SettingCategory.GRAFANA

    val BASE_URL = SettingKey(
        key = "grafana.base-url",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules::httpUrl,
    )
    val PUBLIC_URL = SettingKey(
        key = "grafana.public-url",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules::httpUrl,
    )
    val ADMIN_USER = SettingKey(
        key = "grafana.admin-user",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
    )
    val ADMIN_PASSWORD = SettingKey(
        key = "grafana.admin-password",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        secret = true,
    )
    val MAIN_ORG_ID = SettingKey(
        key = "grafana.main-org-id",
        type = SettingType.Number,
        default = 1,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules.within(1..Int.MAX_VALUE),
    )
    val LOKI_URL = SettingKey(
        key = "grafana.loki-url",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules::httpUrl,
    )
    val LOKI_PROXY_PORT = SettingKey(
        key = "grafana.loki-proxy-port",
        type = SettingType.Number,
        default = 0,
        category = CATEGORY,
        module = MODULE,
        applies = Applies.RECONNECT,
        validate = { if (it == 0 || it in 1024..65535) null else UiMessage("setting.rule.port-or-off") },
    )
    val ACCOUNT_LINKING = SettingKey(
        key = "grafana.account-linking",
        type = SettingType.Flag,
        default = false,
        category = CATEGORY,
        module = MODULE,
        docs = "integrations#grafana",
    )
    val IC_ACTIONS_DASHBOARD_URL = SettingKey(
        key = "grafana.ic-actions-dashboard-url",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules::httpUrl,
    )

    /** Keys whose change opens, moves or closes the port of the log filter. */
    val PROXY_KEYS: Set<String> = setOf(LOKI_PROXY_PORT.key, BASE_URL.key, ADMIN_USER.key, ADMIN_PASSWORD.key)

    val all: List<SettingKey<*>> = listOf(
        BASE_URL, PUBLIC_URL, ADMIN_USER, ADMIN_PASSWORD, MAIN_ORG_ID, LOKI_URL, LOKI_PROXY_PORT, ACCOUNT_LINKING, IC_ACTIONS_DASHBOARD_URL,
    )
}
