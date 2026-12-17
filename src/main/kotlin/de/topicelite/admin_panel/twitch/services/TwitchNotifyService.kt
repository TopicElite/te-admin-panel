package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.twitch.entities.TwitchNotifyConfig
import de.topicelite.admin_panel.twitch.entities.TwitchStreamState
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import de.topicelite.admin_panel.twitch.enums.TwitchStreamStatus
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * The only place that creates, edits or deletes Twitch messages in Discord. Live post, title check,
 * periodic update and offline cleanup all come from [reconcile]; callers only pass the current
 * snapshot or `null`.
 *
 * Not `@Transactional`: Discord calls run asynchronously via `queue`, and state is written in the
 * callback through [TwitchStateService].
 */
@Service
class TwitchNotifyService(
    private val discordGateway: DiscordGateway,
    private val configService: TwitchNotifyConfigService,
    private val stateService: TwitchStateService,
    private val embedService: TwitchEmbedService,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = LoggerFactory.getLogger(TwitchNotifyService::class.java)

    fun reconcile(streamer: TwitchStreamer, snapshot: TwitchStreamSnapshot?) {
        // Only the sending instance posts; a second instance may share the same bot
        if (!discordGateway.sendsToDiscord()) return
        val config = configService.getConfig()
        if (!config.enabled) return

        val state = stateService.getOrCreate(streamer)
        val stateId = state.id ?: return
        val titleFits = snapshot != null && configService.titleMatches(snapshot.title, config)

        when {
            // Offline: clean up whatever is left.
            snapshot == null -> {
                if (state.status == TwitchStreamStatus.OFFLINE && state.messageIdLong == null) return
                deleteMessage(state)
                stateService.applyOffline(stateId)
            }

            // Live but title does not match: the message silently goes away.
            !titleFits -> {
                if (state.messageIdLong != null) deleteMessage(state)
                stateService.applySuppressed(stateId, snapshot)
            }

            // Live and title matches: edit the existing message, otherwise post.
            state.messageIdLong != null -> {
                if (hasNoVisibleChange(state, snapshot)) return
                editMessage(streamer, state, snapshot, config)
            }

            else -> postMessage(streamer, state, snapshot, config)
        }
    }

    /**
     * An edit with identical content costs rate limit for nothing. The viewer count changes almost
     * every time, so this comparison is enough to skip no-op edits.
     */
    private fun hasNoVisibleChange(state: TwitchStreamState, snapshot: TwitchStreamSnapshot): Boolean =
        state.currentTitle == snapshot.title &&
            state.currentGame == snapshot.gameName &&
            state.viewerCount == snapshot.viewerCount

    private fun postMessage(
        streamer: TwitchStreamer,
        state: TwitchStreamState,
        snapshot: TwitchStreamSnapshot,
        config: TwitchNotifyConfig,
    ) {
        val stateId = state.id ?: return
        val channel = guild.getTextChannelById(config.notifyChannelIdLong) ?: run {
            logger.warn("Notify channel {} not found — no live post", config.notifyChannelIdLong)
            return
        }

        // Ping only on the first post of a session. A repost after a title fix keeps the role mention
        // in the text but does not deliver it (empty AllowedMentions).
        val firstPostOfSession = state.pingedAt == null
        val action = channel.sendMessage(buildContent(streamer, snapshot, config))
            .setEmbeds(embedService.buildEmbed(streamer, snapshot))
            .setAllowedMentions(if (firstPostOfSession) listOf(Message.MentionType.ROLE) else emptyList())

        action.queue(
            { message ->
                stateService.applyPosted(stateId, message.idLong, channel.idLong, snapshot, firstPostOfSession)
            },
            { e -> logger.warn("Live post for '{}' failed: {}", streamer.loginName, e.message) },
        )
    }

    private fun editMessage(
        streamer: TwitchStreamer,
        state: TwitchStreamState,
        snapshot: TwitchStreamSnapshot,
        config: TwitchNotifyConfig,
    ) {
        val stateId = state.id ?: return
        val messageId = state.messageIdLong ?: return
        val channel = messageChannel(state) ?: run {
            stateService.clearMessageReference(stateId)
            return
        }

        channel.editMessageById(messageId, buildContent(streamer, snapshot, config))
            .setEmbeds(embedService.buildEmbed(streamer, snapshot))
            .setAllowedMentions(emptyList())
            .queue(
                { stateService.applyEdited(stateId, snapshot) },
                { e ->
                    if (e.isUnknownMessage()) {
                        // Message was deleted manually: drop the reference and repost in the same run
                        // instead of waiting for the next refresh.
                        logger.info("Message for '{}' no longer exists — posting it again", streamer.loginName)
                        stateService.clearMessageReference(stateId)
                        state.messageIdLong = null
                        state.channelIdLong = null
                        postMessage(streamer, state, snapshot, config)
                    } else {
                        logger.warn("Edit for '{}' failed: {}", streamer.loginName, e.message)
                    }
                },
            )
    }

    private fun deleteMessage(state: TwitchStreamState) {
        val messageId = state.messageIdLong ?: return
        val channel = messageChannel(state) ?: return
        channel.deleteMessageById(messageId).queue(
            {},
            { e -> if (!e.isUnknownMessage()) logger.warn("Deleting message {} failed: {}", messageId, e.message) },
        )
    }

    /** Always the channel stored in the state: after a config change the existing message is still in the old one. */
    private fun messageChannel(state: TwitchStreamState): GuildMessageChannel? {
        val channelId = state.channelIdLong ?: return null
        return guild.getTextChannelById(channelId)
    }

    private fun buildContent(
        streamer: TwitchStreamer,
        snapshot: TwitchStreamSnapshot,
        config: TwitchNotifyConfig,
    ): String {
        val text = embedService.renderTemplate(config.messageTemplate, streamer, snapshot)
        return if (config.pingRoleIdLong != 0L) "<@&${config.pingRoleIdLong}> $text" else text
    }

    private fun Throwable.isUnknownMessage(): Boolean =
        this is ErrorResponseException && errorResponse == ErrorResponse.UNKNOWN_MESSAGE
}
