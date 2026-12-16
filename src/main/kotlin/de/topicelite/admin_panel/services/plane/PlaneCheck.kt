package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.CheckFailure
import de.topicelite.admin_panel.settings.CheckResult
import de.topicelite.admin_panel.settings.IntegrationCheck
import de.topicelite.admin_panel.settings.SettingCategory
import org.springframework.stereotype.Component

/** "Verbindung testen" for Plane: token, workspace and projects; webhook secret and provisioning only as notes. */
@Component
class PlaneCheck(
    private val config: PlaneConfig,
    private val api: PlaneApiService,
) : IntegrationCheck {
    override val category = SettingCategory.PLANE

    override fun run(): List<CheckResult> = buildList {
        val apiLabel = UiMessage("integration.check.plane.api")
        if (!config.apiReady()) {
            add(CheckResult(apiLabel, false, UiMessage("integration.check.plane.api.not-configured")))
            return@buildList
        }
        add(check(apiLabel) {
            api.resolveSelfUserId() ?: throw CheckFailure(UiMessage("integration.check.plane.api.no-account"))
            UiMessage("integration.check.plane.api.ok", api.listProjects().size, config.workspaceSlug)
        })
        val secret = config.webhookSecret.isNotBlank()
        add(
            CheckResult(
                UiMessage("integration.check.plane.webhook"), secret,
                UiMessage(if (secret) "integration.check.plane.webhook.ok" else "integration.check.plane.webhook.missing"),
            )
        )
        if (config.provisioningEnabled()) {
            add(CheckResult(UiMessage("integration.check.plane.provisioning"), true, UiMessage("integration.check.plane.provisioning.on")))
        }
    }
}
