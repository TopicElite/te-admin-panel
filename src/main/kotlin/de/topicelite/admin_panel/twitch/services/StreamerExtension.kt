package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.modules.ModuleService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Component

/** Answer of a hook: [error] refuses the change (shown to the user), otherwise [message] is added to "Saved.". */
data class StreamerHookResult(val error: String? = null, val message: String? = null) {
    companion object {
        val OK = StreamerHookResult()
    }
}

/** One extra column of the streamer overview: [headerKey] = message key, [cells] by Discord ID of the linked user. */
data class StreamerColumn(val headerKey: String, val cells: Map<String, StreamerCell>)

data class StreamerCell(val text: String, val hint: String? = null)

/**
 * What a script module adds to the Twitch pages (`TwitchController`), as a Spring bean. The core only asks
 * extensions of active modules ([StreamerExtensions]). Its card on the streamer page is a page slot
 * (`twitch.streamer`), its buttons on the overview `twitch.overview.actions` (`docs/modules.md`).
 */
interface StreamerExtension {
    /** Key of the module the extension belongs to. */
    val module: String

    /** Whoever maintains the module's data may also read the Twitch pages. */
    fun grantsView(user: WebUser): Boolean = false

    /** Before the tier of the streamer linked to [discordId] changes to [newLevel] (`null` = no tier). */
    fun beforeTierChange(discordId: DiscordId, newLevel: Int?, user: WebUser): StreamerHookResult = StreamerHookResult.OK

    /** Before the streamer linked to [oldDiscordId] gets linked to [newDiscordId] (`null` = unlinked). */
    fun beforeDiscordChange(oldDiscordId: DiscordId, newDiscordId: DiscordId?, user: WebUser): StreamerHookResult = StreamerHookResult.OK

    /** Extra column of the overview for the linked users [discordIds]; `null` = none. */
    fun overviewColumn(discordIds: Collection<String>, user: WebUser): StreamerColumn? = null
}

/** The [StreamerExtension]s of active modules. */
@Component
class StreamerExtensions(
    private val extensions: ObjectProvider<StreamerExtension>,
    private val modules: ModuleService,
) {
    fun active(): List<StreamerExtension> = extensions.orderedStream().toList().filter { modules.isEnabled(it.module) }
}
