package de.topicelite.admin_panel.scriptmodules.world

import de.topicelite.admin_panel.modules.ModuleGroup
import de.topicelite.admin_panel.modules.NavItem
import de.topicelite.admin_panel.modules.NavMenu
import de.topicelite.admin_panel.modules.PanelModule
import de.topicelite.admin_panel.modules.PanelPermission
import de.topicelite.admin_panel.modules.ScriptModule

/**
 * Script module `world` for the resource `te_world` (`te_world/` in this repository): map blips, NPCs, elevators and population,
 * `/fivem/world`. Ships with the core release; its user guide page `jobs-world` lives in the jobs module.
 * Docs: `docs/jobs-world.md`.
 */
object WorldModule : ScriptModule {
    const val KEY = "world"
    const val VIEW = "canViewWorld"
    const val MANAGE = "canManageWorld"
    const val POPULATION = "canManagePopulation"

    override val modules = listOf(
        PanelModule(
            key = KEY, group = ModuleGroup.SCRIPTS, enabledByDefault = false, script = "te_world",
            routes = listOf("/fivem/world/**"),
            navigation = listOf(NavItem("/fivem/world", order = 80, menu = NavMenu.FIVEM_CONFIG) { it.has(VIEW) }),
        ),
    )

    override val permissions = listOf(
        PanelPermission.forModule(VIEW, "Welt ansehen (Blips, NPCs, Fahrstühle)", "FiveM Config", "Welt", KEY),
        PanelPermission.forModule(MANAGE, "Welt verwalten (wirkt sofort live)", "FiveM Config", "Welt", KEY),
        PanelPermission.forModule(POPULATION, "Bevölkerung einstellen (Fußgänger, Verkehr, wirkt sofort live)", "FiveM Config", "Welt", KEY),
    )
}
