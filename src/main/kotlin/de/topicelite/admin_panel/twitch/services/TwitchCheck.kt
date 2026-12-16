package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.CheckFailure
import de.topicelite.admin_panel.settings.CheckResult
import de.topicelite.admin_panel.settings.IntegrationCheck
import de.topicelite.admin_panel.settings.SettingCategory
import org.springframework.stereotype.Component

/** "Verbindung testen" for Twitch: one Helix lookup with the app token, which needs valid client credentials. */
@Component
class TwitchCheck(private val helix: TwitchHelixService) : IntegrationCheck {
    override val category = SettingCategory.TWITCH

    override fun run(): List<CheckResult> = listOf(
        check(UiMessage("integration.check.twitch.api")) {
            helix.lookUpOrThrow(PROBE_LOGIN) ?: throw CheckFailure(UiMessage("integration.check.twitch.api.unknown-channel", PROBE_LOGIN))
            UiMessage("integration.check.twitch.api.ok")
        },
    )

    private companion object {
        /** Twitch's own channel; it exists as long as Twitch does. */
        const val PROBE_LOGIN = "twitch"
    }
}
