package de.topicelite.admin_panel.discord.gateway

import net.dv8tion.jda.api.events.GenericEvent
import net.dv8tion.jda.api.hooks.EventListener

/**
 * Hands JDA events to [delegate] only while [active] says its module is on (`BelongsToModule`). The check
 * runs per event, so switching a module takes effect without reconnecting the bot.
 */
class ModuleGatedListener(
    val delegate: EventListener,
    private val active: () -> Boolean,
) : EventListener {
    override fun onEvent(event: GenericEvent) {
        if (active()) delegate.onEvent(event)
    }
}
