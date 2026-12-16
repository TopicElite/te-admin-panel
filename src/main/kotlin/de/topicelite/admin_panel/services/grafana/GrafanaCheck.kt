package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.configs.GrafanaConfig
import de.topicelite.admin_panel.configs.GrafanaLokiProxyConnector
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.CheckResult
import de.topicelite.admin_panel.settings.IntegrationCheck
import de.topicelite.admin_panel.settings.SettingCategory
import org.springframework.stereotype.Component

/** "Verbindung testen" for Grafana: API with the admin account, Loki, the log filter port and the helper script. */
@Component
class GrafanaCheck(
    private val config: GrafanaConfig,
    private val client: GrafanaAdminClient,
    private val proxy: GrafanaLokiProxyConnector,
) : IntegrationCheck {
    override val category = SettingCategory.GRAFANA

    override fun run(): List<CheckResult> = buildList {
        if (!config.isConfigured()) {
            add(CheckResult(UiMessage("integration.check.grafana"), false, UiMessage("integration.check.grafana.not-configured")))
            return@buildList
        }
        add(check(UiMessage("integration.check.grafana.api")) {
            UiMessage("integration.check.grafana.api.ok", client.listOrgs().size)
        })
        if (config.lokiUrl.isNotBlank()) {
            add(check(UiMessage("integration.check.grafana.loki")) { UiMessage("integration.check.grafana.loki.ok", client.lokiLabels().size) })
        }
        if (config.lokiProxyPort > 0) {
            val failure = proxy.failure
            add(
                CheckResult(
                    UiMessage("integration.check.grafana.log-filter"), failure == null && proxy.activePort > 0,
                    if (failure != null) UiMessage(IntegrationCheck.TECHNICAL_ERROR, failure)
                    else UiMessage("integration.check.grafana.log-filter.ok", proxy.activePort.toString()),
                )
            )
        }
        if (config.accountLinkingEnabled()) {
            add(check(UiMessage("integration.check.grafana.helper")) {
                client.linkedUserId(PROBE_DISCORD_ID)
                UiMessage("integration.check.grafana.helper.ok", GrafanaAdminClient.LINK_HELPER)
            })
        }
    }

    private companion object {
        /** Never a real Discord ID: the helper only has to answer. */
        val PROBE_DISCORD_ID = DiscordId(1)
    }
}
