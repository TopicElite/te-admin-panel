package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.discord.DiscordId

/** Discord IDs as the bridge sends them: `discord:123…` or just the number. */
object BridgeDiscordIds {

    const val PREFIX = "discord:"

    /**
     * The account id, or `null` for anything else. FiveM hands the bridge real account ids only, so `0` or a
     * negative number gets the same answer as unreadable text.
     */
    fun parse(raw: String): DiscordId? = raw.removePrefix(PREFIX).toLongOrNull()?.let(DiscordId::orNull)
}
