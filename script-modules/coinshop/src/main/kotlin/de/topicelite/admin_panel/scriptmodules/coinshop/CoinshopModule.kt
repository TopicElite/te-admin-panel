package de.topicelite.admin_panel.scriptmodules.coinshop

import de.topicelite.admin_panel.handbook.HandbookGroup
import de.topicelite.admin_panel.handbook.HandbookPage
import de.topicelite.admin_panel.modules.ModuleGroup
import de.topicelite.admin_panel.modules.NavItem
import de.topicelite.admin_panel.modules.NavMenu
import de.topicelite.admin_panel.modules.PanelModule
import de.topicelite.admin_panel.modules.PanelPermission
import de.topicelite.admin_panel.modules.ScriptModule

/**
 * Script module `coinshop`: the coin shop of the resource `te_coinshop` (`/fivem/coinshop`): catalogue, drops, settings,
 * Tebex packages, vouchers, coins through the order inbox.
 */
object CoinshopModule : ScriptModule {
    const val KEY = "coinshop"
    const val VIEW = "canViewCoinshop"
    const val MANAGE = "canManageCoinshop"
    const val COINS = "canManageCoinshopCoins"

    override val modules = listOf(
        PanelModule(
            key = KEY, group = ModuleGroup.SCRIPTS, enabledByDefault = false, script = "te_coinshop",
            routes = listOf("/fivem/coinshop/**"),
            navigation = listOf(NavItem("/fivem/coinshop", order = 50, menu = NavMenu.FIVEM_DATA) { it.has(VIEW) }),
        ),
    )

    override val permissions = listOf(
        PanelPermission.forModule(VIEW, "Coin-Shop ansehen (Katalog, Drops, Konten, Verlauf)", "FiveM Daten", "Coin-Shop", KEY),
        PanelPermission.forModule(MANAGE, "Coin-Shop verwalten (Fahrzeuge, Kategorien, Drops, Einstellungen, Tebex-Pakete)", "FiveM Daten", "Coin-Shop", KEY),
        PanelPermission.forModule(COINS, "Coins vergeben und Gutscheine anlegen (nur Admin vergibt)", "FiveM Daten", "Coin-Shop", KEY, adminOnly = true),
    )

    override val handbookPages = listOf(
        HandbookPage("coinshop", HandbookGroup.GAME_DATA) { it.nav("/fivem/coinshop") },
    )
}
