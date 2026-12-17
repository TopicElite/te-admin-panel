package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.i18n.UiMessage
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import de.topicelite.admin_panel.discord.repositories.TicketCategoryRepository
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.repositories.TicketSystemConfigRepository
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.GuildChannelDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.SendResult
import de.topicelite.admin_panel.entities.SentEmbed
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.SentEmbedSource
import de.topicelite.admin_panel.repositories.SentEmbedRepository
import de.topicelite.admin_panel.services.database.EmbedChannelPermissionService
import de.topicelite.admin_panel.services.roadmap.ChangelogPostsChangedEvent
import de.topicelite.admin_panel.utils.HexColor
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * "Sent embeds": posts from the embed builder, the Discord changelog and `/template-post` (only with
 * "make editable in the panel"), stored with their message ID for later editing, plus the import of
 * older bot posts ([SentEmbedImporter]). System messages are neither stored nor offered for import.
 * Permissions: [SentEmbedAccess].
 *
 * JDA calls use `complete()` and are caught here: an exception through the transaction proxy would
 * otherwise also roll back marking the entry as deleted in Discord.
 */
@Service
@Transactional
class SentEmbedService(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val sentEmbedRepository: SentEmbedRepository,
    private val embedBuilderService: EmbedBuilderService,
    embedChannelPermissionService: EmbedChannelPermissionService,
    ticketSystemConfigRepository: TicketSystemConfigRepository,
    ticketCategoryRepository: TicketCategoryRepository,
    ticketRepository: TicketRepository,
    private val eventPublisher: ApplicationEventPublisher,
) {
    private val guild: Guild get() = discordGateway.requireGuild()
    private val logger = logger()

    private val access = SentEmbedAccess(
        discordGateway, discordBindingService, embedChannelPermissionService,
        ticketSystemConfigRepository, ticketCategoryRepository, ticketRepository,
    )
    private val importer = SentEmbedImporter(discordGateway, access, sentEmbedRepository, embedBuilderService) { message, channel, payload, source, createdAt ->
        record(message = message, channel = channel, payload = payload, source = source, createdBy = null, createdAt = createdAt)
    }

    /** Result of an API action: value, or HTTP status plus error text (`deleted` = the 410 case). */
    sealed class Outcome<out T> {
        data class Ok<T>(val value: T) : Outcome<T>()
        data class Fail(val status: Int, val error: UiMessage, val deleted: Boolean = false) : Outcome<Nothing>()
    }

    // Discord IDs as strings: JS loses precision on long IDs.
    data class SentEmbedDto(
        val id: Long,
        val channelId: String,
        val channelName: String,
        val messageId: String,
        val messageUrl: String,
        val source: String,
        val sourceName: String,
        val title: String,
        val accentColor: String,
        val componentsJson: String,
        val createdByName: String?,
        /** ISO without seconds in the system time zone (`2026-10-01T14:03`); the frontend formats it. */
        val createdAt: String,
        val editedByName: String?,
        val editedAt: String?,
        val deletedInDiscord: Boolean,
        /** Set only in the builder preload: `true` = freshly read from Discord, `false` = stored state. */
        val liveRead: Boolean? = null,
    )

    data class ImportCandidateDto(
        val channelId: String,
        val channelName: String,
        val messageId: String,
        val messageUrl: String,
        /** ISO without seconds in the system time zone (`2026-10-01T14:03`); the frontend formats it. */
        val createdAt: String,
        val title: String,
        val accentColor: String,
        val componentsJson: String,
    )

    fun canAccessChannel(webUser: WebUser, channelId: Long): Boolean = access.canAccessChannel(webUser, channelId)

    fun isImportBlockedChannel(channelId: Long, categoryIds: Set<Long> = access.ticketCategoryIds()): Boolean =
        access.isImportBlockedChannel(channelId, categoryIds)

    /** Channels the user may browse on "sent embeds". */
    fun getImportChannels(webUser: WebUser): List<GuildChannelDto> {
        val channels = embedBuilderService.getAllowedChannels(webUser).toMutableList()
        if (webUser.permissions.canManageDeployRequests && channels.none { it.id == access.changelogChannelId }) {
            discordBindingService.textChannel(ChannelBindingEvent.CHANGELOG)
                ?.let { channels += GuildChannelDto(it.idLong, "#${it.name}", it.parentCategory?.name) }
        }
        val categoryIds = access.ticketCategoryIds()
        return channels.filter { !access.isImportBlockedChannel(it.id, categoryIds) }
    }

    fun record(
        message: Message,
        channel: GuildMessageChannel,
        payload: EmbedPayloadDto,
        source: SentEmbedSource,
        createdBy: WebUser?,
        title: String? = null,
        templateId: Long? = null,
        createdAt: LocalDateTime = utcNow(),
    ): SentEmbed {
        val entry = SentEmbed(
            channelId = channel.idLong,
            channelName = "#${channel.name}",
            messageId = message.idLong,
            source = source,
            templateId = templateId,
            createdBy = createdBy,
            createdAt = createdAt,
        )
        applyPayload(entry, payload, title)
        return sentEmbedRepository.save(entry)
    }

    fun listForUser(webUser: WebUser, source: SentEmbedSource?): List<SentEmbedDto> {
        val entries = if (source != null) sentEmbedRepository.findBySourceOrderByCreatedAtDesc(source)
        else sentEmbedRepository.findAllByOrderByCreatedAtDesc()
        val allowed = access.accessibleChannelIds(webUser)
        return entries
            .filter { allowed == null || it.channelId in allowed }
            .map { toDto(it) }
    }

    /** Removes the entry from the list only; the message in Discord stays untouched. */
    fun remove(id: Long, webUser: WebUser): Outcome<Unit> {
        val entry = when (val found = accessibleEntry(id, webUser)) {
            is Outcome.Fail -> return found
            is Outcome.Ok -> found.value
        }
        sentEmbedRepository.delete(entry)
        changelogChanged(entry)
        return Outcome.Ok(Unit)
    }

    /**
     * Builder preload for `/embed?sentId=`: rereads the message live from Discord and falls back to the
     * stored state when that fails (channel gone, deleted, not representable).
     * `null` = not found or no permission.
     */
    fun loadForEditor(id: Long, webUser: WebUser): SentEmbedDto? {
        val entry = sentEmbedRepository.findById(id).orElse(null) ?: return null
        if (!access.canAccessChannel(webUser, entry.channelId)) return null
        val channel = messageChannel(entry.channelId) ?: return toDto(entry, liveRead = false)
        val live = readLive(entry, channel)
        val dto = toDto(entry, liveRead = live != null)
        return if (live != null) dto.copy(accentColor = live.accentColor, componentsJson = componentsJson(live)) else dto
    }

    /** Reads the message and keeps `deletedInDiscord` current; `null` when it is unreadable or not representable. */
    private fun readLive(entry: SentEmbed, channel: GuildMessageChannel): EmbedPayloadDto? = try {
        val message = channel.retrieveMessageById(entry.messageId).complete()
        if (entry.deletedInDiscord) {
            entry.deletedInDiscord = false
            sentEmbedRepository.save(entry)
        }
        embedBuilderService.readPayload(message)
    } catch (e: ErrorResponseException) {
        if (e.errorResponse == ErrorResponse.UNKNOWN_MESSAGE) {
            entry.deletedInDiscord = true
            sentEmbedRepository.save(entry)
        } else {
            logger.warn("Live read of message {} failed: {}", entry.messageId, e.meaning)
        }
        null
    } catch (e: Exception) {
        logger.warn("Live read of message {} failed: {}", entry.messageId, e.message)
        null
    }

    /**
     * Writes the new payload into the same Discord message via `editMessageById`. If it was deleted there,
     * the payload is still stored (so "send again" uses it), the entry is marked deleted and 410 is
     * reported; there is **no** silent repost.
     *
     * [checkAccess] = false only for callers that checked the permission themselves (roadmap post).
     * [webUser] = null only for automatic edits (roadmap post after a Plane status change); `editedBy`
     * then stays empty.
     */
    fun update(id: Long, payloadJson: String, title: String?, webUser: WebUser?, checkAccess: Boolean = true): Outcome<String> {
        val entry = sentEmbedRepository.findById(id).orElse(null) ?: return Outcome.Fail(404, UiMessage("embed.error.entry-not-found"))
        if (checkAccess && (webUser == null || !access.canAccessChannel(webUser, entry.channelId))) return Outcome.Fail(403, UiMessage("embed.error.channel-forbidden"))
        // `EmbedBuilderService.sendTo` guards the repost itself
        if (!discordGateway.sendsToDiscord()) return Outcome.Fail(409, UiMessage("embed.error.sending-disabled"))
        val payload = embedBuilderService.parsePayload(payloadJson)
        val components = embedBuilderService.buildComponents(payload)
        if (components.isEmpty()) return Outcome.Fail(400, UiMessage("embed.error.empty"))
        val channel = messageChannel(entry.channelId) ?: return Outcome.Fail(404, UiMessage("embed.error.channel-gone"))

        val editData = MessageEditBuilder()
            .setReplace(true)
            .useComponentsV2()
            .setComponents(Container.of(components).withAccentColor(embedBuilderService.parseColor(payload.accentColor)))
            .build()
        try {
            channel.editMessageById(entry.messageId, editData).complete()
        } catch (e: ErrorResponseException) {
            if (e.errorResponse == ErrorResponse.UNKNOWN_MESSAGE) {
                applyPayload(entry, payload, title)
                entry.deletedInDiscord = true
                sentEmbedRepository.save(entry)
                return Outcome.Fail(410, UiMessage("embed.error.deleted"), deleted = true)
            }
            logger.warn("Editing message {} failed: {}", entry.messageId, e.meaning)
            return Outcome.Fail(502, UiMessage("embed.error.edit-rejected", e.meaning))
        } catch (e: Exception) {
            logger.warn("Editing message {} failed: {}", entry.messageId, e.message)
            return Outcome.Fail(502, UiMessage("embed.error.edit-rejected", e.message.orEmpty()))
        }

        saveEdited(entry, payload, title, webUser)
        return Outcome.Ok(messageUrl(entry.channelId, entry.messageId))
    }

    /**
     * After 410: sends a new message into the same channel and replaces the message ID.
     * Without [payloadJson] the stored state is sent.
     */
    fun repost(id: Long, payloadJson: String?, title: String?, webUser: WebUser): Outcome<String> {
        val entry = when (val found = accessibleEntry(id, webUser)) {
            is Outcome.Fail -> return found
            is Outcome.Ok -> found.value
        }
        val channel = messageChannel(entry.channelId) ?: return Outcome.Fail(404, UiMessage("embed.error.channel-gone"))
        val payload = if (!payloadJson.isNullOrBlank()) embedBuilderService.parsePayload(payloadJson)
        else storedPayload(entry)

        return when (val result = embedBuilderService.sendTo(channel, payload)) {
            is SendResult.Rejected -> Outcome.Fail(result.status, result.error)
            is SendResult.Sent -> {
                entry.messageId = result.message.idLong
                saveEdited(entry, payload, title, webUser)
                Outcome.Ok(result.message.jumpUrl)
            }
        }
    }

    /** Preview for the import by message link (right click -> "Copy link"). */
    fun previewLink(link: String, webUser: WebUser): Outcome<ImportCandidateDto> = importer.previewLink(link, webUser)

    /** The last [limit] messages of a channel: only own, representable and not yet imported ones. */
    fun scanChannel(channelId: Long, limit: Int, webUser: WebUser): Outcome<List<ImportCandidateDto>> =
        importer.scanChannel(channelId, limit, webUser)

    /** Imports the selected messages. Already stored and unrepresentable ones are skipped. */
    fun importMessages(channelId: Long, messageIds: List<Long>, webUser: WebUser): Outcome<Int> =
        importer.importMessages(channelId, messageIds, webUser)

    fun deriveTitle(payload: EmbedPayloadDto): String = SentEmbedTitles.derive(payload)

    fun messageUrl(channelId: Long, messageId: Long): String =
        "https://discord.com/channels/${guild.id}/$channelId/$messageId"

    private fun accessibleEntry(id: Long, webUser: WebUser): Outcome<SentEmbed> {
        val entry = sentEmbedRepository.findById(id).orElse(null) ?: return Outcome.Fail(404, UiMessage("embed.error.entry-not-found"))
        if (!access.canAccessChannel(webUser, entry.channelId)) return Outcome.Fail(403, UiMessage("embed.error.channel-forbidden"))
        return Outcome.Ok(entry)
    }

    private fun messageChannel(channelId: Long): GuildMessageChannel? =
        guild.getChannelById(GuildMessageChannel::class.java, channelId)

    private fun saveEdited(entry: SentEmbed, payload: EmbedPayloadDto, title: String?, webUser: WebUser?) {
        applyPayload(entry, payload, title)
        entry.deletedInDiscord = false
        entry.editedAt = utcNow()
        entry.editedBy = webUser
        sentEmbedRepository.save(entry)
        changelogChanged(entry)
    }

    private fun changelogChanged(entry: SentEmbed) {
        if (entry.source == SentEmbedSource.DEPLOY_CHANGELOG) eventPublisher.publishEvent(ChangelogPostsChangedEvent())
    }

    private fun applyPayload(entry: SentEmbed, payload: EmbedPayloadDto, title: String?) {
        val wasDerived = SentEmbedTitles.isDerived(entry.title, storedPayload(entry))
        // Store as #RRGGBB, exactly as sent to Discord: the value ends up in a style attribute in the list,
        // and unchecked free text from the request does not belong there
        entry.accentColor = HexColor.of(embedBuilderService.parseColor(payload.accentColor).rgb)
        entry.componentsJson = componentsJson(payload)
        entry.title = SentEmbedTitles.resolve(entry.title, wasDerived, title, payload)
    }

    private fun storedPayload(entry: SentEmbed): EmbedPayloadDto {
        val components = try {
            mapper.readValue<List<EmbedComponentDto>>(entry.componentsJson)
        } catch (_: Exception) {
            emptyList()
        }
        return EmbedPayloadDto(accentColor = entry.accentColor, components = components)
    }

    private fun toDto(entry: SentEmbed, liveRead: Boolean? = null) = SentEmbedDto(
        id = entry.id!!,
        channelId = entry.channelId.toString(),
        channelName = entry.channelName,
        messageId = entry.messageId.toString(),
        messageUrl = messageUrl(entry.channelId, entry.messageId),
        source = entry.source.name,
        sourceName = entry.source.displayName,
        title = SentEmbedTitles.plain(entry.title).ifEmpty { entry.title },
        accentColor = entry.accentColor,
        componentsJson = entry.componentsJson,
        createdByName = entry.createdBy?.user?.username,
        createdAt = SystemTime.format(entry.createdAt, LIST_TIME_PATTERN),
        editedByName = entry.editedBy?.user?.username,
        editedAt = entry.editedAt?.let { SystemTime.format(it, LIST_TIME_PATTERN) },
        deletedInDiscord = entry.deletedInDiscord,
        liveRead = liveRead,
    )

    companion object {
        const val DEFAULT_SCAN = 200
        const val MAX_SCAN = 1000

        private const val LIST_TIME_PATTERN = "yyyy-MM-dd'T'HH:mm"
        internal val LIST_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern(LIST_TIME_PATTERN)

        private val mapper = jacksonObjectMapper()

        internal fun componentsJson(payload: EmbedPayloadDto): String = mapper.writeValueAsString(payload.components)
    }
}
