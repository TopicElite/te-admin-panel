package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.handbook.HandbookGroup
import de.topicelite.admin_panel.handbook.HandbookPage
import de.topicelite.admin_panel.modules.ModuleGroup
import de.topicelite.admin_panel.modules.NavItem
import de.topicelite.admin_panel.modules.NavMenu
import de.topicelite.admin_panel.modules.PageSlot
import de.topicelite.admin_panel.modules.PanelModule
import de.topicelite.admin_panel.modules.PanelPermission
import de.topicelite.admin_panel.modules.ScriptModule

/**
 * Script module folder `garages` with two modules for the resource `te_garage` (`te_garage/` in this repository):
 * `garages` (garage config with draft and deploy, `/fivem/garages`) and `fleet` (faction vehicles, live in the vehicle
 * table of the framework, `/fivem/fleet` and a tab on the job page). Docs: `docs/vehicle-scripts.md`.
 */
object GaragesModule : ScriptModule {
    const val GARAGES = "garages"
    const val FLEET = "fleet"
    const val MANAGE_GARAGES = "canManageGarages"
    const val MANAGE_FLEET = "canManageFleet"

    override val modules = listOf(
        PanelModule(
            key = GARAGES, group = ModuleGroup.SCRIPTS, enabledByDefault = false, script = "te_garage",
            routes = listOf("/fivem/garages/**"),
            navigation = listOf(NavItem("/fivem/garages", order = 50, menu = NavMenu.FIVEM_CONFIG) { it.has(MANAGE_GARAGES) }),
        ),
        PanelModule(
            key = FLEET, group = ModuleGroup.FIVEM, enabledByDefault = false, script = "te_garage",
            routes = listOf("/fivem/fleet/**"),
            navigation = listOf(NavItem("/fivem/fleet", order = 60, menu = NavMenu.FIVEM_CONFIG) { it.has(MANAGE_FLEET) }),
        ),
    )

    override val permissions = listOf(
        PanelPermission.forModule(MANAGE_GARAGES, "Garagen verwalten", "FiveM Config", "Garagen & Flotte", GARAGES),
        PanelPermission.forModule(MANAGE_FLEET, "Fraktionsflotte verwalten (wirkt sofort live)", "FiveM Config", "Garagen & Flotte", FLEET),
    )

    override val settings = FleetSettings.all

    override val handbookPages = listOf(
        HandbookPage("garages", HandbookGroup.GAME_CONTENT) { it.nav("/fivem/garages", "/fivem/fleet") },
    )

    override val slots = listOf(
        PageSlot("job.tabs", FLEET, "fragments/fleet-job :: tab", visible = { it.has(MANAGE_FLEET) }),
        PageSlot("job.stats", FLEET, "fragments/fleet-job :: stats"),
        PageSlot("job.tab", FLEET, "fragments/fleet-job :: content", visible = { it.has(MANAGE_FLEET) }),
        PageSlot("job.end", FLEET, "fragments/fleet-job :: end", visible = { it.has(MANAGE_FLEET) }),
        PageSlot("job.points", GARAGES, "fragments/fleet-job :: garages"),
    )
}
