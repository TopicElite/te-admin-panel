package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto
import de.topicelite.admin_panel.discord.services.SentEmbedService.ImportCandidateDto
import de.topicelite.admin_panel.discord.services.SentEmbedService.Outcome
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.SentEmbedSource
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.SentEmbedRepository
import de.topicelite.admin_panel.time.SystemTime
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import org.slf4j.LoggerFactory
import java.time.LocalDateTime

/** Speichert eine übernommene Nachricht (in [SentEmbedService.record]). */
internal fun interface SentEmbedRecorder {
    fun record(message: Message, channel: GuildMessageChannel, payload: EmbedPayloadDto, source: SentEmbedSource, createdAt: LocalDateTime)
}

/**
 * Import älterer **eigener** Bot-Posts: per Nachrichten-Link oder Kanal-Scan. Webhook- und fremde
 * Nachrichten, die Ticket-Panel-Nachricht und Nachrichten, die der Builder nicht abbilden kann,
 * werden nie angeboten. Gebaut von [SentEmbedService].
 */
internal class SentEmbedImporter(
    private val discordGateway: DiscordGateway,
    private val access: SentEmbedAccess,
    private val sentEmbedRepository: SentEmbedRepository,
    private val embedBuilderService: EmbedBuilderService,
    private val recorder: SentEmbedRecorder,
) {
    private val logger = LoggerFactory.getLogger(SentEmbedService::class.java)
    private val guild: Guild get() = discordGateway.requireGuild()

    private val messageLinkRegex = Regex(
        """^https?://(?:(?:ptb|canary)\.)?discord(?:app)?\.com/channels/(\d+)/(\d+)/(\d+)/?(?:[?#].*)?$""",
    )

    fun previewLink(link: String, webUser: WebUser): Outcome<ImportCandidateDto> {
        val match = messageLinkRegex.matchEntire(link.trim())
            ?: return Outcome.Fail(400, UiMessage("embed.error.invalid-link"))
        val (guildId, channelIdStr, messageIdStr) = match.destructured
        if (guildId.toLongOrNull() != guild.idLong) return Outcome.Fail(400, UiMessage("embed.error.other-guild"))
        val channelId = channelIdStr.toLongOrNull() ?: return Outcome.Fail(400, UiMessage("embed.error.invalid-channel"))
        val messageId = messageIdStr.toLongOrNull() ?: return Outcome.Fail(400, UiMessage("embed.error.invalid-message"))

        access.importCheck(webUser, channelId)?.let { return it }
        if (access.ticketPanelMessageId() == messageId) return Outcome.Fail(403, UiMessage("embed.error.ticket-panel"))
        if (sentEmbedRepository.existsByMessageId(messageId)) return Outcome.Fail(400, UiMessage("embed.error.already-listed"))
        val channel = messageChannel(channelId) ?: return Outcome.Fail(400, UiMessage("embed.error.channel-not-found"))

        val message = when (val read = retrieve(channel, messageId)) {
            is Outcome.Fail -> return read
            is Outcome.Ok -> read.value
        }
        if (message.isWebhookMessage || message.author.idLong != guild.jda.selfUser.idLong) {
            return Outcome.Fail(422, UiMessage("embed.error.not-own"))
        }
        val payload = embedBuilderService.readPayload(message)
            ?: return Outcome.Fail(422, UiMessage("embed.error.unsupported"))
        return Outcome.Ok(toCandidate(message, channel, payload))
    }

    fun scanChannel(channelId: Long, limit: Int, webUser: WebUser): Outcome<List<ImportCandidateDto>> {
        access.importCheck(webUser, channelId)?.let { return it }
        val channel = messageChannel(channelId) ?: return Outcome.Fail(400, UiMessage("embed.error.channel-not-found"))
        val stored = sentEmbedRepository.findByChannelId(channelId).map { it.messageId }.toSet()
        val panelMessageId = access.ticketPanelMessageId()

        val messages = when (val history = recentMessages(channel, limit.coerceIn(1, SentEmbedService.MAX_SCAN))) {
            is Outcome.Fail -> return history
            is Outcome.Ok -> history.value
        }
        val candidates = messages
            .filter { it.idLong !in stored && it.idLong != panelMessageId }
            .mapNotNull { msg -> embedBuilderService.readPayload(msg)?.let { toCandidate(msg, channel, it) } }
        return Outcome.Ok(candidates)
    }

    fun importMessages(channelId: Long, messageIds: List<Long>, webUser: WebUser): Outcome<Int> {
        access.importCheck(webUser, channelId)?.let { return it }
        val channel = messageChannel(channelId) ?: return Outcome.Fail(400, UiMessage("embed.error.channel-not-found"))
        val source = if (channelId == access.changelogChannelId) SentEmbedSource.DEPLOY_CHANGELOG else SentEmbedSource.IMPORTED
        val panelMessageId = access.ticketPanelMessageId()

        var imported = 0
        for (messageId in messageIds.distinct()) {
            if (messageId == panelMessageId || sentEmbedRepository.existsByMessageId(messageId)) continue
            val message = try {
                channel.retrieveMessageById(messageId).complete()
            } catch (e: Exception) {
                logger.info("Import: message {} in #{} not readable: {}", messageId, channel.name, e.message)
                continue
            }
            val payload = embedBuilderService.readPayload(message) ?: continue
            recorder.record(message, channel, payload, source, SystemTime.utcOf(message.timeCreated)!!)
            imported++
        }
        return Outcome.Ok(imported)
    }

    private fun messageChannel(channelId: Long): GuildMessageChannel? =
        guild.getChannelById(GuildMessageChannel::class.java, channelId)

    private fun retrieve(channel: GuildMessageChannel, messageId: Long): Outcome<Message> = try {
        Outcome.Ok(channel.retrieveMessageById(messageId).complete())
    } catch (e: ErrorResponseException) {
        val error = if (e.errorResponse == ErrorResponse.UNKNOWN_MESSAGE) UiMessage("embed.error.message-not-found")
        else UiMessage("embed.error.discord", e.meaning)
        Outcome.Fail(400, error)
    } catch (e: Exception) {
        Outcome.Fail(400, UiMessage("embed.error.read-failed", e.message.orEmpty()))
    }

    /** Die letzten [max] Nachrichten in Schritten von [HISTORY_PAGE]; scheitert ein späterer Schritt, gilt das bisher Gelesene. */
    private fun recentMessages(channel: GuildMessageChannel, max: Int): Outcome<List<Message>> {
        val messages = mutableListOf<Message>()
        try {
            val history = channel.history
            while (messages.size < max) {
                val batch = history.retrievePast(minOf(HISTORY_PAGE, max - messages.size)).complete()
                if (batch.isEmpty()) break
                messages += batch
            }
        } catch (e: Exception) {
            logger.warn("Channel scan in #{} failed: {}", channel.name, e.message)
            if (messages.isEmpty()) return Outcome.Fail(502, UiMessage("embed.error.scan-failed", e.message.orEmpty()))
        }
        return Outcome.Ok(messages)
    }

    private fun toCandidate(message: Message, channel: GuildMessageChannel, payload: EmbedPayloadDto) = ImportCandidateDto(
        channelId = channel.id,
        channelName = "#${channel.name}",
        messageId = message.id,
        messageUrl = message.jumpUrl,
        createdAt = message.timeCreated.atZoneSameInstant(SystemTime.zone()).format(SentEmbedService.LIST_TIME_FORMATTER),
        title = SentEmbedTitles.derive(payload),
        accentColor = payload.accentColor,
        componentsJson = SentEmbedService.componentsJson(payload),
    )

    private companion object {
        /** Discords Höchstzahl je Abruf des Nachrichtenverlaufs. */
        const val HISTORY_PAGE = 100
    }
}
