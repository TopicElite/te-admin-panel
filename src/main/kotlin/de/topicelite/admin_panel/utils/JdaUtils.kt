package de.topicelite.admin_panel.utils

import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel
import net.dv8tion.jda.api.interactions.Interaction
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback

fun IReplyCallback.replyEphemeral(message: String) = reply(message).setEphemeral(true).queue()

/** Antwort, wenn [attachedGuildChannel] `null` liefert: Der Bot sieht den Kanal nicht. */
const val CHANNEL_NOT_ACCESSIBLE_TEXT =
    "Der Bot kann diesen Kanal nicht sehen. Bitte gib ihm dort das Recht „Kanal ansehen“ oder wende dich an einen Admin."

/**
 * Der Kanal einer Interaktion als **Cache-Instanz**, mit der der Bot arbeiten kann — oder `null`.
 *
 * Seit JDA 6.7 (Discords Kanal-Verschleierung, Pflicht ab 16.11.2026) liefert `event.channel` für
 * einen Kanal, den der Bot nicht sehen darf, eine **abgekoppelte** Momentaufnahme
 * (`isDetached`). Lesen geht, aber `delete()`, `sendMessage`, `manager`, `members` und
 * Rechte-Überschreibungen werfen sofort (`DetachedEntityException` bzw.
 * `ObfuscatedChannelException`) — die Interaktion bliebe dann unbeantwortet. Im Cache steht so ein
 * Kanal nur **verschleiert** (`isObfuscated`, ohne echten Namen und Rechte); auch damit geht nichts.
 *
 * Deshalb: Kanal-Aktionen aus Interaktionen nie über `event.channel`, sondern über diese Funktion,
 * und bei `null` ephemer mit [CHANNEL_NOT_ACCESSIBLE_TEXT] antworten. Gateway-Ereignisse
 * (`MessageReceivedEvent` & Co.) betrifft das nicht — die kommen nur aus sichtbaren Kanälen.
 */
fun Interaction.attachedGuildChannel(): GuildChannel? {
    val guild = guild ?: return null
    if (guild.isDetached) return null
    val channel = guild.getGuildChannelById(channelIdLong) ?: return null
    return channel.takeUnless { it.isDetached || it.isObfuscated }
}
