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
 * Die einzige Stelle, die Discord-Nachrichten für Twitch erzeugt, ändert oder löscht.
 * Alle vier Anforderungen (Live-Post, Titel-Überwachung, periodisches Update, Offline-Löschung)
 * fallen aus [reconcile] — jeder Aufrufer liefert nur „Streamer X ist gerade so live" bzw. `null`.
 *
 * Bewusst **nicht** `@Transactional`: die Discord-Calls laufen asynchron über `queue`, geschrieben
 * wird erst im Callback über [TwitchStateService].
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
        // Live-Posts nur von Prod — Dev nutzt denselben Bot im echten Server
        if (!discordGateway.sendsToDiscord()) return
        val config = configService.getConfig()
        if (!config.enabled) return

        val state = stateService.getOrCreate(streamer)
        val stateId = state.id ?: return
        val titleFits = snapshot != null && configService.titleMatches(snapshot.title, config)

        when {
            // Offline: alles aufräumen, was noch steht.
            snapshot == null -> {
                if (state.status == TwitchStreamStatus.OFFLINE && state.messageIdLong == null) return
                deleteMessage(state)
                stateService.applyOffline(stateId)
            }

            // Live, aber Titel passt nicht: Nachricht verschwindet stillschweigend.
            !titleFits -> {
                if (state.messageIdLong != null) deleteMessage(state)
                stateService.applySuppressed(stateId, snapshot)
            }

            // Live und Titel passt: Nachricht existiert → editieren, sonst posten.
            state.messageIdLong != null -> {
                if (hasNoVisibleChange(state, snapshot)) return
                editMessage(streamer, state, snapshot, config)
            }

            else -> postMessage(streamer, state, snapshot, config)
        }
    }

    /**
     * Ein Edit mit identischem Inhalt kostet Rate-Limit ohne Nutzen. Der Zuschauerzähler ändert
     * sich fast immer, deshalb reicht dieser Vergleich, um Leerläufe zu unterdrücken.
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

        // Ping nur beim ersten Post pro Session. Beim Repost nach einer Titel-Korrektur bleibt die
        // Rollen-Erwähnung im Text stehen, wird aber nicht mehr zugestellt (leere AllowedMentions).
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
                        // Nachricht wurde manuell gelöscht: Bezug lösen und im selben Durchlauf
                        // neu posten, statt bis zum nächsten Refresh blind zu bleiben.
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

    /**
     * Immer der im State gespeicherte Channel: wird der Channel in der Config gewechselt, liegt
     * die bestehende Nachricht noch im alten Kanal.
     */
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
