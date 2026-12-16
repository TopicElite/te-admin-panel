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
 * Neue Beiträge im Bug-Forum → Meldungen in Plane, spätere Nachrichten → Kommentare.
 *
 * Bewusst `onMessageReceived` statt `onChannelCreate`: Bei einem Forenbeitrag feuert
 * `ChannelCreateEvent`, **bevor** der Text da ist. Die Startnachricht hat dieselbe ID wie der Thread.
 *
 * Der Discord-Beitrag ist die dauerhafte Aufzeichnung: Geht in Plane etwas schief, bleibt er stehen
 * und der Bot schreibt den Grund in den Thread.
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

    /** ⚠️ Der Bot-Check ist der Schleifenschutz: Plane-Kommentar → Nachricht im Thread → Kommentar in Plane → … */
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
        // Hier Aussortiertes erreicht den Dienst nie und muss mitgezählt werden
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

    /** Angepinnt, damit der Link oben im Beitrag bleibt. Nicht übernommene Dateien werden genannt. */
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
     * Discord-Anhänge liegen hinter signierten CDN-Adressen, die ablaufen — deshalb herunterladen statt
     * verlinken. Nur, was Plane annimmt (Bilder und Videos bis zur Größengrenze); der Rest bleibt im Beitrag.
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
     * Scheitert der Text, bleibt es still — eine Fehlermeldung auf jede Chat-Nachricht wäre schlimmer
     * als ein verlorener Kommentar. Scheitert eine Datei, sagt der Bot es, sonst hält die Person ihren
     * Screenshot für übertragen. Eine Nachricht nur mit Datei ist der Normalfall und wird übernommen.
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
