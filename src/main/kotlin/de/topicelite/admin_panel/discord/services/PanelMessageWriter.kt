package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.i18n.UiMessage
import net.dv8tion.jda.api.components.MessageTopLevelComponent
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder
import org.slf4j.Logger
import java.util.concurrent.ConcurrentHashMap

/**
 * Senden, Bearbeiten und Löschen der Panel-Nachrichten für den [DiscordCommunityPublisher] — mit
 * `complete()`, also nur auf HTTP-Threads. Merkt sich die IDs aller gesendeten Panel-Nachrichten,
 * damit der Lösch-Listener ohne DB-Zugriff filtern kann.
 */
internal class PanelMessageWriter(
    private val guild: () -> Guild,
    private val logger: Logger,
) {
    private val panelMessageIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    fun isPanelMessage(messageId: Long): Boolean = panelMessageIds.contains(messageId)

    fun remember(messageId: Long) {
        panelMessageIds.add(messageId)
    }

    fun forget(messageId: Long) {
        panelMessageIds.remove(messageId)
    }

    fun messageUrl(channelId: Long, messageId: Long): String =
        "https://discord.com/channels/${guild().idLong}/$channelId/$messageId"

    fun findChannel(channelId: Long): GuildMessageChannel? =
        if (channelId == 0L) null else guild().getChannelById(GuildMessageChannel::class.java, channelId)

    /**
     * Bearbeitet die bestehende Nachricht an Ort und Stelle oder sendet neu. Neu gesendet wird bei
     * [forceNew], Kanalwechsel oder wenn Discord die Nachricht nicht mehr kennt; eine alte Nachricht
     * wird vorher nach Möglichkeit gelöscht.
     */
    fun publish(
        components: List<MessageTopLevelComponent>,
        channelId: Long,
        oldChannelId: Long,
        oldMessageId: Long,
        forceNew: Boolean,
        saveRef: (channelId: Long, messageId: Long) -> Unit,
    ): PanelPublishResult {
        if (components.isEmpty()) return PanelPublishResult.Failed(UiMessage("discord-admin.publish.empty"))
        val channel = findChannel(channelId) ?: return PanelPublishResult.Failed(UiMessage("discord-admin.publish.channel-missing"))

        return try {
            if (oldMessageId != 0L && oldChannelId == channelId && !forceNew) {
                editInPlace(channel, channelId, oldMessageId, components)?.let { return it }
            } else if (oldMessageId != 0L) {
                deleteMessage(effectiveChannel(oldChannelId, channelId), oldMessageId)
            }
            sendNew(channel, channelId, components, saveRef)
        } catch (e: ErrorResponseException) {
            logger.warn("Panel message in channel {} rejected: {} ({})", channelId, e.meaning, e.errorResponse)
            PanelPublishResult.Failed(discordErrorMessage(e))
        } catch (e: InsufficientPermissionException) {
            PanelPublishResult.Failed(discordErrorMessage(e))
        } catch (e: IllegalArgumentException) {
            PanelPublishResult.Failed(UiMessage("discord-admin.publish.invalid", e.message ?: ""))
        } catch (e: IllegalStateException) {
            PanelPublishResult.Failed(UiMessage("discord-admin.publish.invalid", e.message ?: ""))
        }
    }

    /** `null` = Nachricht in Discord gelöscht, also neu senden. */
    private fun editInPlace(
        channel: GuildMessageChannel,
        channelId: Long,
        messageId: Long,
        components: List<MessageTopLevelComponent>,
    ): PanelPublishResult? = try {
        val edit = MessageEditBuilder()
            .setReplace(true)
            .useComponentsV2()
            .setComponents(components)
            .setAllowedMentions(emptyList())
            .build()
        channel.editMessageById(messageId, edit).complete()
        panelMessageIds.add(messageId)
        PanelPublishResult.Updated(messageId, messageUrl(channelId, messageId))
    } catch (e: ErrorResponseException) {
        if (e.errorResponse != ErrorResponse.UNKNOWN_MESSAGE) throw e
        panelMessageIds.remove(messageId)
        null
    }

    private fun sendNew(
        channel: GuildMessageChannel,
        channelId: Long,
        components: List<MessageTopLevelComponent>,
        saveRef: (channelId: Long, messageId: Long) -> Unit,
    ): PanelPublishResult {
        val create = MessageCreateBuilder()
            .useComponentsV2()
            .setComponents(components)
            .setAllowedMentions(emptyList())
            .build()
        val message = channel.sendMessage(create).complete()
        try {
            saveRef(channelId, message.idLong)
        } catch (e: Exception) {
            // Ohne gespeicherte ID wäre die Nachricht verwaist — lieber wieder entfernen.
            logger.error("Message ID {} could not be saved: {}", message.idLong, e.message, e)
            message.delete().queue(null) { }
            return PanelPublishResult.Failed(UiMessage("discord-admin.publish.id-not-saved"))
        }
        panelMessageIds.add(message.idLong)
        return PanelPublishResult.Posted(message.idLong, message.jumpUrl)
    }

    /** `true` = weg, auch wenn sie schon fehlte. */
    fun deleteMessage(channelId: Long, messageId: Long): Boolean {
        panelMessageIds.remove(messageId)
        val channel = findChannel(channelId) ?: return true
        return try {
            channel.deleteMessageById(messageId).complete()
            true
        } catch (e: ErrorResponseException) {
            val gone = e.errorResponse == ErrorResponse.UNKNOWN_MESSAGE || e.errorResponse == ErrorResponse.UNKNOWN_CHANNEL
            if (!gone) logger.warn("Panel message {} not deleted: {}", messageId, e.meaning)
            gone
        } catch (e: Exception) {
            logger.warn("Panel message {} not deleted: {}", messageId, e.message)
            false
        }
    }

    /** Liest live aus Discord, ob die gespeicherte Nachricht noch existiert. */
    fun messageStatus(channelId: Long, messageId: Long): PanelMessageStatus {
        val channel = findChannel(channelId) ?: return PanelMessageStatus.CHANNEL_MISSING
        return try {
            channel.retrieveMessageById(messageId).complete()
            PanelMessageStatus.OK
        } catch (e: ErrorResponseException) {
            when (e.errorResponse) {
                ErrorResponse.UNKNOWN_MESSAGE -> PanelMessageStatus.MISSING
                ErrorResponse.UNKNOWN_CHANNEL -> PanelMessageStatus.CHANNEL_MISSING
                else -> PanelMessageStatus.UNKNOWN
            }
        } catch (e: Exception) {
            logger.debug("messageStatus({}, {}) not determinable: {}", channelId, messageId, e.message)
            PanelMessageStatus.UNKNOWN
        }
    }

    companion object {
        /** Kanal der gesendeten Nachricht; ältere Einträge ohne eigenen Wert fallen auf den Ziel-Kanal zurück. */
        fun effectiveChannel(messageChannelId: Long, channelId: Long): Long =
            if (messageChannelId != 0L) messageChannelId else channelId
    }
}
