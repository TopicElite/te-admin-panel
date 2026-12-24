package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.handbook.HandbookGroup
import de.topicelite.admin_panel.handbook.HandbookPage
import de.topicelite.admin_panel.modules.ModuleGroup
import de.topicelite.admin_panel.modules.NavItem
import de.topicelite.admin_panel.modules.NavMenu
import de.topicelite.admin_panel.modules.PanelModule
import de.topicelite.admin_panel.modules.PanelPermission
import de.topicelite.admin_panel.modules.ScriptModule

/**
 * Script module `economy`: the price catalogue of the resource `te_economy` (`/fivem/economy`). It works on the same
 * game-database tables as the in-game menu of te_economy, so there is no second store: the panel is one more editor.
 */
object EconomyModule : ScriptModule {
    const val KEY = "economy"
    const val RESOURCE = "te_economy"
    const val VIEW = "canViewEconomy"
    const val EDIT = "canEditEconomy"

    override val modules = listOf(
        PanelModule(
            key = KEY, group = ModuleGroup.SCRIPTS, enabledByDefault = false, script = RESOURCE,
            routes = listOf("/fivem/economy/**"),
            navigation = listOf(NavItem("/fivem/economy", order = 10, menu = NavMenu.ECONOMY) { it.has(VIEW) }),
        ),
    )

    override val permissions = listOf(
        PanelPermission.forModule(VIEW, "Preiskatalog ansehen (Kategorien, Preise, Revisionen)", "FiveM Daten", "Preiskatalog", KEY),
        PanelPermission.forModule(EDIT, "Preise und Multiplikatoren ändern, zurücksetzen und Revisionen zurückrollen", "FiveM Daten", "Preiskatalog", KEY),
    )

    override val handbookPages = listOf(
        HandbookPage("economy", HandbookGroup.GAME_DATA) { it.nav("/fivem/economy") },
    )
}
