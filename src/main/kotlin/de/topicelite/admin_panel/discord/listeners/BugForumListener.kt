package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.services.plane.BugAttachment
import de.topicelite.admin_panel.services.plane.BugReportResult
import de.topicelite.admin_panel.services.plane.BugReportService
import de.topicelite.admin_panel.services.plane.PlaneApiService
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import net.dv8tion.jda.api.events.message.MessageReceivedEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit

/**
 * New posts in the bug forum become Plane reports, later messages become comments.
 *
 * `onMessageReceived` instead of `onChannelCreate`: for a forum post `ChannelCreateEvent` fires
 * **before** the text exists. The starter message has the same ID as the thread.
 *
 * The Discord post is the permanent record: if Plane fails, it stays and the bot posts the reason
 * in the thread.
 */
@BelongsToModule("plane")
@Component
class BugForumListener(
    private val planeConfig: PlaneConfig,
    private val discordBindingService: DiscordBindingService,
    private val bugReportService: BugReportService,
    private val bot: BotTexts,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(BugForumListener::class.java)

    /** ⚠️ The bot check prevents a loop: Plane comment → thread message → Plane comment → … */
    override fun onMessageReceived(event: MessageReceivedEvent) {
        if (!planeConfig.bugForumReady()) return
        if (event.author.isBot) return
        val thread = event.channel as? ThreadChannel ?: return
        if (thread.parentChannel.idLong != discordBindingService.channel(ChannelBindingEvent.PLANE_BUG_FORUM)) return

        if (event.message.idLong != thread.idLong) {
            mirrorReplyAsComment(event, thread)
            return
        }
        val member = event.member ?: return
        if (!discordBindingService.isTeam(member)) {
            thread.sendMessage(bot.get("bot.plane.bug.team-only")).queue()
            return
        }
        createReport(event, thread, member)
    }

    private fun createReport(event: MessageReceivedEvent, thread: ThreadChannel, member: Member) {
        val attachments = collectAttachments(event)
        // Attachments filtered out here never reach the service and must be counted too
        val filteredOut = event.message.attachments.size - attachments.size
        val result = bugReportService.createFromForumPost(
            tagNames = thread.appliedTags.map { it.name },
            title = thread.name,
            bodyText = event.message.contentDisplay,
            reporter = member.discordId,
            reporterDisplayName = member.effectiveName,
            reporterAvatarUrl = member.effectiveAvatarUrl,
            threadIdLong = thread.idLong,
            threadUrl = event.message.jumpUrl,
            attachments = attachments,
        )
        when (result) {
            is BugReportResult.Created -> announceCreated(thread, result, filteredOut)
            is BugReportResult.NoProjectTag -> thread.sendMessage(
                bot.get("bot.plane.bug.no-tag", result.knownTags.joinToString(", "))
            ).queue()
            is BugReportResult.UnknownProject -> {
                logger.error("Tag points to unknown Plane project: {}", result.identifier)
                thread.sendMessage(bot.get("bot.plane.bug.unknown-project", result.identifier)).queue()
            }
            is BugReportResult.Failed -> thread.sendMessage(bot.get("bot.plane.bug.failed")).queue()
        }
    }

    /** Pinned so the link stays at the top of the post. Attachments not transferred are listed. */
    private fun announceCreated(thread: ThreadChannel, result: BugReportResult.Created, filteredOut: Int) {
        val hint = buildString {
            if (!result.authorLinked) append("\n").append(bot.get("bot.plane.bug.author-not-linked"))
            if (result.attachmentsUploaded > 0) append("\n").append(bot.get("bot.plane.files-transferred", result.attachmentsUploaded))
            val notApplied = result.attachmentsSkipped + filteredOut
            if (notApplied > 0) append("\n").append(bot.get("bot.plane.bug.files-not-applied", notApplied))
        }
        thread.sendMessage(bot.get("bot.plane.bug.created", result.url, hint)).queue({ sent ->
            sent.pin().queue({}, { ex -> logger.warn("Pinning failed: {}", ex.message) })
        }, { ex -> logger.error("Reply in thread failed: {}", ex.message) })
        logger.info("Bug report created from thread {}: {}", thread.idLong, result.url)
    }

    /**
     * Discord attachments sit behind signed CDN URLs that expire, so they are downloaded instead of
     * linked. Only what Plane accepts (images and videos up to the size limit); the rest stays in the post.
     */
    private fun collectAttachments(event: MessageReceivedEvent): List<BugAttachment> =
        event.message.attachments.mapNotNull { attachment ->
            val type = attachment.contentType?.substringBefore(';')?.trim().orEmpty()
            if (!type.startsWith("image/") && !type.startsWith("video/")) return@mapNotNull null
            if (attachment.size > PlaneApiService.MAX_ATTACHMENT_BYTES) {
                logger.info("Attachment '{}' skipped: {} bytes", attachment.fileName, attachment.size)
                return@mapNotNull null
            }
            try {
                val bytes = attachment.proxy.download().get(PlaneModalParts.DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS).use { it.readBytes() }
                BugAttachment(attachment.fileName, type, bytes)
            } catch (ex: Exception) {
                logger.warn("Attachment '{}' could not be loaded: {}", attachment.fileName, ex.message)
                null
            }
        }

    /**
     * A failed text stays silent: an error reply to every chat message would be worse than a lost
     * comment. A failed file is reported, otherwise the person thinks their screenshot arrived.
     * A message with only a file is the normal case and is transferred.
     */
    private fun mirrorReplyAsComment(event: MessageReceivedEvent, thread: ThreadChannel) {
        val text = event.message.contentDisplay.trim()
        val attachments = collectAttachments(event)
        if (text.isBlank() && attachments.isEmpty() && event.message.attachments.isEmpty()) return

        val member = event.member ?: return
        val skippedInDiscord = event.message.attachments.size - attachments.size
        try {
            val skippedInPlane = bugReportService.addCommentFromThread(
                threadIdLong = thread.idLong,
                authorDisplayName = member.effectiveName,
                author = member.discordId,
                text = text,
                attachments = attachments,
            )
            val notApplied = skippedInDiscord + skippedInPlane
            if (notApplied > 0) {
                thread.sendMessage(bot.get("bot.plane.bug.comment-files-not-applied", notApplied)).queue()
            }
        } catch (ex: Exception) {
            logger.warn("Comment from thread {} not taken over: {}", thread.idLong, ex.message)
        }
    }
}
