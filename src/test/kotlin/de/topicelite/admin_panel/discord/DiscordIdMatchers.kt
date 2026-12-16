package de.topicelite.admin_panel.discord

import org.mockito.ArgumentMatchers

/**
 * Mockito matcher for a [DiscordId] parameter. On the JVM the parameter is its `long`, so the matcher is
 * `anyLong()`; that returns `0`, which [DiscordId] rejects, hence a valid stand-in for the call itself.
 */
fun anyDiscordId(): DiscordId {
    ArgumentMatchers.anyLong()
    return DiscordId(1)
}
