package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.settings.CheaterStatsSettings
import de.topicelite.admin_panel.settings.CheckFailure
import de.topicelite.admin_panel.settings.CheckResult
import de.topicelite.admin_panel.settings.IntegrationCheck
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Component

/**
 * Address and token of CheaterStats, read live from the settings ([CheaterStatsSettings]). [enabled] is the
 * module switch `cheaterstats` plus a token; it replaces the former switch in `config_cheater_stats`.
 */
@Component
class CheaterStatsConnection(
    private val settings: SettingsService,
    private val modules: ModuleService,
) {
    val apiToken: String get() = settings.text(CheaterStatsSettings.API_TOKEN)

    val baseUrl: String get() = settings.text(CheaterStatsSettings.BASE_URL).trim().trimEnd('/')

    fun enabled(): Boolean = modules.isEnabled(PanelModules.CHEATERSTATS) && apiToken.isNotBlank() && baseUrl.isNotBlank()
}

/** "Verbindung testen": `apikeystats` costs no tokens and refreshes the quota card on the way. */
@Component
class CheaterStatsCheck(
    private val connection: CheaterStatsConnection,
    @Lazy private val keyStatusService: CheaterStatsKeyStatusService,
) : IntegrationCheck {
    override val category = SettingCategory.CHEATERSTATS

    override fun run(): List<CheckResult> = listOf(
        if (!connection.enabled()) {
            CheckResult(LABEL, false, UiMessage("integration.check.cheaterstats.no-token"))
        } else {
            check(LABEL) {
                if (!keyStatusService.refresh(source = "panel")) throw CheckFailure(UiMessage("integration.check.cheaterstats.failed"))
                val status = keyStatusService.get()
                status?.tokensRemaining?.let { UiMessage("integration.check.cheaterstats.ok-remaining", it) } ?: UiMessage("integration.check.cheaterstats.ok")
            }
        },
    )

    private companion object {
        val LABEL = UiMessage("integration.check.cheaterstats")
    }
}
