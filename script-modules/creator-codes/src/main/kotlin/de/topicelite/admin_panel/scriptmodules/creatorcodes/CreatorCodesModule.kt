package de.topicelite.admin_panel.scriptmodules.creatorcodes

import de.topicelite.admin_panel.handbook.HandbookGroup
import de.topicelite.admin_panel.handbook.HandbookPage
import de.topicelite.admin_panel.modules.ModuleGroup
import de.topicelite.admin_panel.modules.PageSlot
import de.topicelite.admin_panel.modules.PanelModule
import de.topicelite.admin_panel.modules.PanelPermission
import de.topicelite.admin_panel.modules.ScriptModule

/**
 * Script module `creator-codes`: creator codes of the resource `te_creatorcode` (`/twitch/creator-codes`, card on the
 * streamer page, column in the Twitch overview). Needs `twitch` (streamers, tiers); the money
 * rewards come from the game tables of te_economy when it runs.
 */
object CreatorCodesModule : ScriptModule {
    const val KEY = "creator-codes"
    const val MANAGE = "canManageCreatorCodes"

    override val modules = listOf(
        PanelModule(
            key = KEY, group = ModuleGroup.SCRIPTS, requires = setOf("twitch"), enabledByDefault = false,
            script = "te_creatorcode",
            routes = listOf("/twitch/creator-codes/**", "/twitch/streamer/*/creatorcode"),
        ),
    )

    override val permissions = listOf(
        PanelPermission.forModule(MANAGE, "Creator Codes verwalten", "Twitch", null, KEY),
    )

    override val handbookPages = listOf(
        HandbookPage("creator-codes", HandbookGroup.TOOLS) { it.nav("/twitch") },
    )

    override val slots = listOf(
        PageSlot("twitch.overview.actions", KEY, "twitch/creator-code-card :: overview-button"),
        PageSlot("twitch.streamer", KEY, "twitch/creator-code-card :: card"),
    )
}
