package de.topicelite.admin_panel.utils

import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel
import net.dv8tion.jda.api.interactions.Interaction
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback

fun IReplyCallback.replyEphemeral(message: String) = reply(message).setEphemeral(true).queue()

/** Reply when [attachedGuildChannel] returns `null`: the bot cannot see the channel. */
const val CHANNEL_NOT_ACCESSIBLE_TEXT =
    "Der Bot kann diesen Kanal nicht sehen. Bitte gib ihm dort das Recht „Kanal ansehen“ oder wende dich an einen Admin."

/**
 * The channel of an interaction as a **cache instance** the bot can work with, or `null`.
 *
 * With Discord's channel obfuscation, `event.channel` for a channel the bot may not see is a **detached**
 * snapshot (`isDetached`). Reading works, but `delete()`, `sendMessage`, `manager`, `members` and permission
 * overrides throw at once (`DetachedEntityException` or `ObfuscatedChannelException`), leaving the interaction
 * unanswered. In the cache such a channel is only **obfuscated** (`isObfuscated`, without real name and
 * rights); that does not work either.
 *
 * So channel actions from interactions never go through `event.channel` but through this function, and on
 * `null` reply ephemerally with [CHANNEL_NOT_ACCESSIBLE_TEXT]. Gateway events (`MessageReceivedEvent` etc.)
 * are not affected: they only come from visible channels.
 */
fun Interaction.attachedGuildChannel(): GuildChannel? {
    val guild = guild ?: return null
    if (guild.isDetached) return null
    val channel = guild.getGuildChannelById(channelIdLong) ?: return null
    return channel.takeUnless { it.isDetached || it.isObfuscated }
}
