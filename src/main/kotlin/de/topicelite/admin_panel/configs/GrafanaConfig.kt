package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.settings.GrafanaSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * Grafana integration, read live from the settings ([GrafanaSettings]) and the module switch `grafana`.
 *
 * The panel talks to the Grafana HTTP API with the basic auth of a server admin: the accounts are spread
 * over several organisations (one per Grafana group), and a service account token only covers one.
 */
@Component
class GrafanaConfig(
    private val settings: SettingsService,
    private val modules: ModuleService,
) {
    val baseUrl: String get() = settings.text(GrafanaSettings.BASE_URL).trimEnd('/')

    /** Links for people; falls back to the API address. */
    val publicUrl: String get() = settings.text(GrafanaSettings.PUBLIC_URL).trimEnd('/').ifBlank { baseUrl }

    val adminUser: String get() = settings.text(GrafanaSettings.ADMIN_USER)

    val adminPassword: String get() = settings.text(GrafanaSettings.ADMIN_PASSWORD)

    val lokiUrl: String get() = settings.text(GrafanaSettings.LOKI_URL).trimEnd('/')

    val lokiProxyPort: Int get() = settings.get(GrafanaSettings.LOKI_PROXY_PORT)

    /** The unfiltered organisation the dashboards are copied from. Never a group. */
    val mainOrgId: Long get() = settings.get(GrafanaSettings.MAIN_ORG_ID).toLong()

    val icActionsDashboardUrl: String get() = settings.text(GrafanaSettings.IC_ACTIONS_DASHBOARD_URL)

    fun isConfigured(): Boolean =
        modules.isEnabled(PanelModules.GRAFANA) && baseUrl.isNotBlank() && adminUser.isNotBlank() && adminPassword.isNotBlank()

    /** Team accounts are linked through the helper script on the Grafana host. */
    fun accountLinkingEnabled(): Boolean = isConfigured() && settings.get(GrafanaSettings.ACCOUNT_LINKING)

    /** The port the log filter should listen on, 0 = none. */
    fun wantedProxyPort(): Int = if (isConfigured() && lokiUrl.isNotBlank()) lokiProxyPort else 0
}
