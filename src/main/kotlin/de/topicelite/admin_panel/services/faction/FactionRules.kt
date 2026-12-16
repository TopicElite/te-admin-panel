package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.HouseRuleSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * The owner switches of the faction management (settings `factions.warns`, `factions.alliances`, `factions.trial`,
 * all on by default). Off hides the part on the pages and refuses its routes; stored data stays untouched and
 * shows up again once the switch is back on. Read live, a change needs no restart.
 */
@Component
class FactionRules(private val settings: SettingsService) {
    fun warns(): Boolean = settings.get(HouseRuleSettings.FACTION_WARNS)
    fun alliances(): Boolean = settings.get(HouseRuleSettings.FACTION_ALLIANCES)
    fun trial(): Boolean = settings.get(HouseRuleSettings.FACTION_TRIAL)

    fun requireWarns() {
        if (!warns()) throw FactionException(UiMessage("faction.error.warns-off"))
    }

    fun requireAlliances() {
        if (!alliances()) throw FactionException(UiMessage("faction.error.alliances-off"))
    }

    fun requireTrial() {
        if (!trial()) throw FactionException(UiMessage("faction.error.trial-off"))
    }
}
