package de.topicelite.admin_panel.scriptmodules.jobs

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
 * Script module `jobs` for the resource `te_jobs` (`te_jobs/` in this repository): `/fivem/jobs` with grades, settings
 * and locations, the faction ban of a character and the tab "Job" on the faction page. Ships with the core release.
 * Without a running te_jobs the pages show a notice ([de.topicelite.admin_panel.modules.ScriptResources]).
 * Docs: `docs/jobs-world.md`.
 */
object JobsModule : ScriptModule {
    const val KEY = "jobs"
    const val VIEW = "canViewJobs"
    const val MANAGE = "canManageJobs"

    override val modules = listOf(
        PanelModule(
            key = KEY, group = ModuleGroup.SCRIPTS, enabledByDefault = false, script = "te_jobs",
            routes = listOf("/fivem/jobs/**", "/fivem/character/*/faction-ban/**"),
            navigation = listOf(NavItem("/fivem/jobs", order = 70, menu = NavMenu.FIVEM_CONFIG) { it.has(VIEW) }),
        ),
    )

    override val permissions = listOf(
        PanelPermission.forModule(VIEW, "Jobs ansehen", "FiveM Config", "Jobs", KEY),
        PanelPermission.forModule(MANAGE, "Jobs verwalten (wirkt sofort live)", "FiveM Config", "Jobs", KEY),
    )

    override val handbookPages = listOf(
        HandbookPage("jobs-world", HandbookGroup.GAME_CONTENT) { it.nav("/fivem/jobs", "/fivem/world") },
    )

    override val slots = listOf(
        PageSlot("character.data", KEY, "fivem/job-slots :: faction-ban"),
        PageSlot("character.dialogs", KEY, "fivem/job-slots :: faction-ban-dialog"),
        PageSlot("faction.tabs", KEY, "fivem/job-slots :: faction-tabs"),
        PageSlot("faction.tab", KEY, "fivem/job-slots :: faction-content"),
    )
}
