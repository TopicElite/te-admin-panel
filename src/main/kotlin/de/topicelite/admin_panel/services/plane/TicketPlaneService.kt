package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.discord.services.TicketService
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.PlaneTicketLink
import de.topicelite.admin_panel.entities.PlaneTicketReply
import de.topicelite.admin_panel.entities.PlaneTicketReplyKind
import de.topicelite.admin_panel.entities.PlaneTicketReplyStatus
import de.topicelite.admin_panel.repositories.PlaneTicketLinkRepository
import de.topicelite.admin_panel.repositories.PlaneTicketReplyRepository
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Support-Tickets ↔ Plane (`docs/handbook/discord.md#plane-handover`): Übergabe,
 * Nachtrag aus dem Kontextmenü und Antwortvorschläge. Den Rückkanal aus dem Webhook übernimmt
 * [TicketPlaneFeedback]. An den Spieler geht nur, was jemand sendet.
 *
 * Läuft nie auf dem JDA-Event-Thread (Aufrufer: Worker des Listeners), deshalb sind `complete()`-Aufrufe erlaubt.
 */
@Service
class TicketPlaneService(
    private val planeConfig: PlaneConfig,
    private val mainConfig: MainConfig,
    private val planeApiService: PlaneApiService,
    private val planeProvisionService: PlaneProvisionService,
    private val linkRepository: PlaneTicketLinkRepository,
    private val replyRepository: PlaneTicketReplyRepository,
    private val ticketRepository: TicketRepository,
    private val ticketService: TicketService,
    private val notificationService: NotificationService,
    private val bot: BotTexts,
    txAdminService: TxAdminService,
    serverRoles: GameServerRoles,
    discordGateway: DiscordGateway,
    templates: DiscordTemplateService,
) {
    private val logger = LoggerFactory.getLogger(TicketPlaneService::class.java)

    private val channels = TicketPlaneChannels(discordGateway, ticketService, ticketRepository, templates, logger)

    private val feedback = TicketPlaneFeedback(
        planeConfig, planeApiService, linkRepository, replyRepository, ticketRepository,
        notificationService, txAdminService, serverRoles, channels, logger, bot,
    )

    companion object {
        /** Plane schickt denselben Statuswechsel teils doppelt (`state`/`state_id`) — so lange sammeln. */
        const val STATE_DEBOUNCE_S = 20L
        const val MAX_SCREENSHOTS = 10
        const val REPLY_TEXT_MAX = 1800
        private const val HISTORY_LIMIT = 200
        private const val HISTORY_TIMEOUT_SECONDS = 20L
        private const val DOWNLOAD_TIMEOUT_SECONDS = 30L
        private const val ATTACHED_TEXT_MAX = 4000
        private const val MISSING_LIST_MAX = 1200
        private val TIME = DateTimeFormatter.ofPattern("HH:mm")

        /** Platzhalter der Ablehnung: steht er noch im Text, geht die Antwort nicht raus. */
        fun rejectPlaceholder(bot: BotTexts): String = bot.get("bot.plane.reply.reject-placeholder")

        /** Texte an den Spieler: Ich-Form, ohne „wir“, ohne Ausrufezeichen. */
        fun proposalText(bot: BotTexts, kind: PlaneTicketReplyKind, liveSince: LocalTime?, channelOpen: Boolean): String = when (kind) {
            PlaneTicketReplyKind.DEPLOYED -> bot.get("bot.plane.reply.text.deployed")
            PlaneTicketReplyKind.LIVE -> buildString {
                append(liveSince?.let { bot.get("bot.plane.reply.text.live-since", it.format(TIME)) }
                    ?: bot.get("bot.plane.reply.text.live-now"))
                append(" ")
                append(bot.get(if (channelOpen) "bot.plane.reply.text.again-here" else "bot.plane.reply.text.again-new-ticket"))
            }
            PlaneTicketReplyKind.REJECTED -> bot.get("bot.plane.reply.text.rejected", rejectPlaceholder(bot))
        }

        /** Beschreibung in Plane: Zusammenfassung + Fußzeile, keine Spielerdaten. */
        fun buildDescription(bot: BotTexts, summary: String, ticketNumber: Long, categoryLabel: String, openedAt: LocalDateTime,
                             panelUrl: String?, actorName: String): String =
            summaryHtml(summary) + bot.get(
                "bot.plane.description.footer", ticketNumber.toString(), escapeHtml(categoryLabel),
                SystemTime.format(openedAt, "dd.MM.yyyy"), panelLinkHtml(bot, panelUrl), escapeHtml(actorName),
            )

        fun escapeHtml(text: String): String = PlaneHtml.escapeWithQuotes(text)

        /** Kanal offen für den Spieler (geschlossene sieht er nicht mehr, gelöschte gibt es nicht). */
        fun isOpenForPlayer(status: TicketStatus) =
            status == TicketStatus.OPENED || status == TicketStatus.AUTOCLOSE || status == TicketStatus.CLOSEREQUEST

        private fun summaryHtml(summary: String): String =
            if (summary.isBlank()) "" else "<p>${escapeHtml(summary).replace("\n", "<br>")}</p>"

        private fun panelLinkHtml(bot: BotTexts, panelUrl: String?): String =
            panelUrl?.let { " · " + bot.get("bot.plane.description.panel-link", it) } ?: ""
    }

    /** Doppelklick-Schutz der Übergabe (Plane prüft `external_id` nicht atomar). */
    private val handoverInFlight = ConcurrentHashMap.newKeySet<Long>()

    fun rejectPlaceholder(): String = TicketPlaneService.rejectPlaceholder(bot)

    fun panelUrl(ticketNumber: Long): String? =
        mainConfig.domain.takeIf { it.isNotBlank() }?.let { "$it/tickets/$ticketNumber" }

    fun activeLink(ticketId: Long): PlaneTicketLink? =
        linkRepository.findByTicketId(ticketId)?.takeIf { it.resolvedAt == null }

    /** Ziel der Übergabe in Plane. */
    private data class HandoverTarget(
        val issueId: String,
        val projectId: String,
        val key: String,
        val created: Boolean,
        val authorLinked: Boolean,
    )

    /** Übergabe abgelehnt, ohne dass etwas schiefging; [reason] geht an die Person zurück. */
    private class HandoverRefused(val reason: String) : RuntimeException(reason)

    fun handover(input: TicketHandoverInput): TicketHandoverResult {
        if (!handoverInFlight.add(input.ticketId)) return TicketHandoverResult.Failed(bot.get("bot.plane.handover.running"))
        try {
            val ticket = ticketRepository.findById(input.ticketId).orElse(null)
                ?: return TicketHandoverResult.Failed(bot.get("bot.plane.ticket.not-found"))
            activeLink(input.ticketId)?.let { return TicketHandoverResult.AlreadyLinked(it.issueKey, planeApiService.issueUrl(it.issueKey)) }

            val target = input.targetKey?.let(::existingTarget) ?: newWorkItem(input, ticket)
            val count = linkRepository.countByPlaneIssueIdAndResolvedAtIsNull(target.issueId) + 1
            if (!target.created) commentAttachedTicket(ticket, target, input, count)
            saveLink(input, ticket, target)
            val (uploaded, notTransferred) = if (input.takeScreenshots) uploadScreenshots(ticket, target) else 0 to emptyList()

            val url = planeApiService.issueUrl(target.key)
            announceHandover(ticket, input.actor, target.key, url, target.created, count)
            return TicketHandoverResult.Linked(target.key, url, target.created, count, uploaded, notTransferred, target.authorLinked)
        } catch (refused: HandoverRefused) {
            return TicketHandoverResult.Failed(refused.reason)
        } catch (e: Exception) {
            logger.error("Handover of ticket {} to Plane failed: {}", input.ticketId, e.message, e)
            return TicketHandoverResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            handoverInFlight.remove(input.ticketId)
        }
    }

    private fun existingTarget(key: String): HandoverTarget {
        val ref = planeApiService.findIssueByKey(key) ?: throw HandoverRefused(bot.get("bot.plane.handover.issue-missing", key))
        return HandoverTarget(ref.id, ref.project, key, created = false, authorLinked = true)
    }

    /** Ein POST ins Backlog; bei 409 (gleiche Ticketnummer) wird das vorhandene Element verknüpft. */
    private fun newWorkItem(input: TicketHandoverInput, ticket: Ticket): HandoverTarget {
        val projectKey = input.projectKey ?: throw HandoverRefused(bot.get("bot.plane.handover.no-project"))
        val projectId = planeApiService.resolveProjectId(projectKey)
            ?: throw HandoverRefused(bot.get("bot.plane.handover.project-missing", projectKey))
        val actorName = input.actor.effectiveName
        val planeUserId = planeProvisionService.ensurePlaneUser(input.actor.discordId, actorName, input.actor.effectiveAvatarUrl)
        val authorLinked = planeUserId != null || !planeProvisionService.authorExpected()
        val issue = planeApiService.createWorkItem(
            projectId = projectId,
            title = input.title,
            descriptionHtml = buildDescription(bot, input.summary, ticket.number, ticket.category.label, ticket.openedAt, panelUrl(ticket.number), actorName),
            createdByPlaneUserId = planeUserId,
            externalSource = planeConfig.ticketExternalSource,
            externalId = ticket.number.toString(),
            labelIds = listOfNotNull(ticketLabel(projectId, projectKey)),
        )
        if (issue.existed) logger.info("Ticket #{}: Plane already has the item (409), linking it", ticket.number)
        return HandoverTarget(issue.id, projectId, "$projectKey-${issue.sequenceId}", created = !issue.existed, authorLinked = authorLinked)
    }

    private fun ticketLabel(projectId: String, projectKey: String): String? = try {
        planeApiService.ensureLabel(projectId, planeConfig.ticketLabelName)
    } catch (e: Exception) {
        logger.warn("Label '{}' in {} not available: {}", planeConfig.ticketLabelName, projectKey, e.message)
        null
    }

    private fun commentAttachedTicket(ticket: Ticket, target: HandoverTarget, input: TicketHandoverInput, count: Long) {
        val html = bot.get(
            "bot.plane.description.attached-ticket", ticket.number.toString(), escapeHtml(ticket.category.label), count,
            escapeHtml(input.actor.effectiveName), panelLinkHtml(bot, panelUrl(ticket.number)),
        ) + summaryHtml(input.summary)
        runCatching { planeApiService.addComment(target.projectId, target.issueId, html) }
            .onFailure { logger.warn("Comment on {} not written: {}", target.key, it.message) }
    }

    private fun saveLink(input: TicketHandoverInput, ticket: Ticket, target: HandoverTarget) {
        val link = (linkRepository.findByTicketId(input.ticketId) ?: PlaneTicketLink(ticketId = input.ticketId)).apply {
            ticketNumber = ticket.number
            planeIssueId = target.issueId
            planeProjectId = target.projectId
            issueKey = target.key
            createdIssue = target.created
            linkedByDiscordIdLong = input.actor.idLong
            linkedAt = utcNow()
            lastNotifiedState = null
            resolvedAt = null
        }
        linkRepository.save(link)
    }

    /** Rückgabe: Anzahl hochgeladener Dateien und nicht übernommene (Name + Grund). */
    private fun uploadScreenshots(ticket: Ticket, target: HandoverTarget): Pair<Int, List<String>> {
        val (files, skipped) = collectScreenshots(ticket)
        val rejected = uploadAll(target.projectId, target.issueId, files)
        return (files.size - rejected.size) to (skipped + rejected.map { bot.get("bot.plane.file.rejected", it.fileName) })
    }

    /** Lädt jede Datei hoch; Rückgabe: die, die Plane nicht genommen hat. */
    private fun uploadAll(projectId: String, issueId: String, files: List<BugAttachment>): List<BugAttachment> =
        files.filterNot { f ->
            runCatching { planeApiService.uploadAttachment(projectId, issueId, f.fileName, f.mimeType, f.bytes) }.getOrDefault(false)
        }

    /** Interner Thread (anlegen, Übergebende + Bearbeiter dazu) und öffentlicher Hinweis an den Spieler. */
    private fun announceHandover(ticket: Ticket, actor: Member, key: String, url: String, created: Boolean, count: Long) {
        val thread = channels.ensureInternalThread(ticket, actor)
        val how = if (created) bot.get("bot.plane.handover.how.created") else bot.get("bot.plane.handover.how.attached", count)
        thread?.sendMessage(bot.get("bot.plane.handover.thread-line", actor.effectiveName, key, url, how))
            ?.setAllowedMentions(emptyList())?.queue(null) { logger.warn("Ticket #{}: line in internal thread failed: {}", ticket.number, it.message) }

        if (!isOpenForPlayer(ticket.status)) return
        val channel = channels.guild.getTextChannelById(ticket.textChannelId) ?: return
        channels.sendAsTeam(channel, ticket, DiscordMessageKind.PLANE_HANDOVER, mapOf("staff.name" to actor.effectiveName))
    }

    /** Bilder und Videos aus dem Ticketkanal, älteste zuerst; dazu gehören die Formular-Dateien des Bots. */
    private fun collectScreenshots(ticket: Ticket): Pair<List<BugAttachment>, List<String>> {
        val channel = channels.guild.getTextChannelById(ticket.textChannelId)
            ?: return emptyList<BugAttachment>() to listOf(bot.get("bot.plane.screenshots.channel-missing"))
        val messages = runCatching { channel.iterableHistory.takeAsync(HISTORY_LIMIT).get(HISTORY_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
            .getOrElse { return emptyList<BugAttachment>() to listOf(bot.get("bot.plane.screenshots.history-unreadable")) }
        return downloadAttachments(messages.reversed().flatMap { it.attachments }, MAX_SCREENSHOTS)
    }

    /** Lädt Bilder/Videos herunter (CDN-Links laufen ab). Gibt die geladenen und die übersprungenen (Name + Grund) zurück. */
    fun downloadAttachments(attachments: List<Message.Attachment>, max: Int): Pair<List<BugAttachment>, List<String>> {
        val loaded = mutableListOf<BugAttachment>()
        val skipped = mutableListOf<String>()
        attachments.forEach { a ->
            val type = a.contentType?.substringBefore(';')?.trim().orEmpty()
            when {
                !PlaneApiService.isUploadableType(type) -> Unit // Logs, Textdateien: kein Screenshot
                loaded.size >= max -> skipped += bot.get("bot.plane.file.too-many", a.fileName, max)
                a.size > PlaneApiService.MAX_ATTACHMENT_BYTES -> skipped += bot.get("bot.plane.file.too-large", a.fileName)
                else -> {
                    val file = download(a, type)
                    if (file != null) loaded += file else skipped += bot.get("bot.plane.file.download-failed", a.fileName)
                }
            }
        }
        return loaded to skipped
    }

    private fun download(attachment: Message.Attachment, type: String): BugAttachment? = try {
        val bytes = attachment.proxy.download().get(DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS).use { it.readBytes() }
        BugAttachment(attachment.fileName, type, bytes)
    } catch (e: Exception) {
        null
    }

    /** Kontextmenü „An Plane anhängen“: Text und Bilder als Kommentar. Rückgabe: Text für die ephemere Antwort. */
    fun attachMessage(ticket: Ticket, link: PlaneTicketLink, message: Message, actor: Member): String {
        val (files, skipped) = downloadAttachments(message.attachments, MAX_SCREENSHOTS)
        planeApiService.addComment(link.planeProjectId, link.planeIssueId, attachedMessageHtml(ticket, message, actor, files.size))
        val failed = uploadAll(link.planeProjectId, link.planeIssueId, files).size
        channels.existingInternalThread(ticket)?.sendMessage(bot.get("bot.plane.attach.thread-line", actor.effectiveName, message.jumpUrl, link.issueKey))
            ?.setAllowedMentions(emptyList())?.queue(null) { }
        return buildString {
            append(bot.get("bot.plane.attach.done", link.issueKey, planeApiService.issueUrl(link.issueKey)))
            if (files.isNotEmpty()) append("\n").append(bot.get("bot.plane.files-transferred", files.size - failed))
            val missing = skipped + (if (failed > 0) listOf(bot.get("bot.plane.files-rejected-count", failed)) else emptyList())
            if (missing.isNotEmpty()) append("\n").append(bot.get("bot.plane.not-transferred", missing.joinToString(", ").take(MISSING_LIST_MAX)))
        }
    }

    private fun attachedMessageHtml(ticket: Ticket, message: Message, actor: Member, fileCount: Int): String {
        val author = when {
            message.author.idLong == ticket.openedBy.discordIdLong -> bot.get("bot.plane.description.from-player")
            message.author.isBot -> bot.get("bot.plane.description.from-bot")
            else -> bot.get("bot.plane.description.from-member", message.member?.effectiveName ?: message.author.name)
        }
        val text = message.contentDisplay.trim()
        return bot.get("bot.plane.description.follow-up", ticket.number.toString(), author, escapeHtml(actor.effectiveName)) +
            (if (text.isBlank()) "" else "<blockquote>${escapeHtml(text.take(ATTACHED_TEXT_MAX)).replace("\n", "<br>")}</blockquote>") +
            (if (fileCount == 0) "" else bot.get("bot.plane.description.follow-up.files", fileCount))
    }

    /** Aus `PlaneWebhookService.handle`, eigene Kommentare sind dort schon aussortiert. Wirft nie. */
    fun onWebhook(event: String, action: String, issueId: String, field: String?, oldValue: Any?, newValue: Any?,
                  actorName: String?, commentHtml: String?) =
        feedback.onWebhook(event, action, issueId, field, oldValue, newValue, actorName, commentHtml)

    /** Ergebnis von [sendReply]/[discardReply] für die ephemere Antwort. */
    data class ReplyOutcome(val ok: Boolean, val message: String)

    private class OpenReply(val reply: PlaneTicketReply, val link: PlaneTicketLink, val ticket: Ticket)

    /** Führt [action] nur für einen noch offenen Vorschlag mit Verknüpfung und Ticket aus. */
    private inline fun withOpenReply(replyId: Long, action: (OpenReply) -> ReplyOutcome): ReplyOutcome {
        val reply = replyRepository.findById(replyId).orElse(null) ?: return ReplyOutcome(false, bot.get("bot.plane.reply.not-found"))
        if (reply.status != PlaneTicketReplyStatus.OPEN) return ReplyOutcome(false, bot.get("bot.plane.reply.done"))
        val link = linkRepository.findById(reply.linkId).orElse(null) ?: return ReplyOutcome(false, bot.get("bot.plane.reply.link-not-found"))
        val ticket = ticketRepository.findById(link.ticketId).orElse(null) ?: return ReplyOutcome(false, bot.get("bot.plane.ticket.not-found"))
        return action(OpenReply(reply, link, ticket))
    }

    /**
     * Offenes Ticket → im Kanal (mit Namen der sendenden Person), sonst per Nachricht (privater
     * Thread). [text] = bearbeiteter Text, sonst der gespeicherte.
     */
    fun sendReply(replyId: Long, actor: Member, text: String?, closeRequest: Boolean): ReplyOutcome = withOpenReply(replyId) { open ->
        val finalText = (text ?: open.reply.text).trim().take(REPLY_TEXT_MAX)
        if (finalText.isBlank()) return@withOpenReply ReplyOutcome(false, bot.get("bot.plane.reply.empty"))
        if (finalText.contains(rejectPlaceholder())) return@withOpenReply ReplyOutcome(false, bot.get("bot.plane.reply.reason-missing"))

        val where = deliver(open, actor, finalText, closeRequest)
            ?: return@withOpenReply ReplyOutcome(false, bot.get("bot.plane.reply.player-gone"))
        open.reply.text = finalText
        markHandled(open, PlaneTicketReplyStatus.SENT, actor, bot.get("bot.plane.reply.sent-footer", actor.effectiveName, where))
        ReplyOutcome(true, bot.get("bot.plane.reply.sent", where))
    }

    /** Rückgabe: wohin die Antwort ging, null wenn der Spieler nicht erreichbar ist. */
    private fun deliver(open: OpenReply, actor: Member, finalText: String, closeRequest: Boolean): String? {
        val ticket = open.ticket
        val channel = channels.guild.getTextChannelById(ticket.textChannelId)
        if (isOpenForPlayer(ticket.status) && channel != null) {
            channels.sendAsTeam(channel, ticket, DiscordMessageKind.PLANE_REPLY, mapOf("message" to finalText, "staff.name" to actor.effectiveName), complete = true)
            if (!closeRequest) return bot.get("bot.plane.reply.where.ticket")
            runCatching { ticketService.sendCloseRequest(ticket, bot.get("bot.plane.reply.close-reason", open.link.issueKey)) }
                .onFailure { logger.warn("Ticket #{}: close request not sent: {}", ticket.number, it.message) }
            return bot.get("bot.plane.reply.where.ticket-close")
        }
        val sent = notificationService.sendSanctionInformationToUser(
            ticket.openedBy.discordId, DiscordMessageKind.NOTICE_TICKET_REPLY,
            mapOf("ticket.number" to ticket.number.toString(), "message" to finalText, "staff.name" to actor.effectiveName),
            withAppeal = false,
        )
        return if (sent) bot.get("bot.plane.reply.where.dm") else null
    }

    fun discardReply(replyId: Long, actor: Member): ReplyOutcome = withOpenReply(replyId) { open ->
        markHandled(open, PlaneTicketReplyStatus.DISCARDED, actor, bot.get("bot.plane.reply.discarded-footer", actor.effectiveName))
        ReplyOutcome(true, bot.get("bot.plane.reply.discarded"))
    }

    /** Speichert den Ausgang und schreibt die Vorschlag-Nachricht ohne Knöpfe neu. */
    private fun markHandled(open: OpenReply, status: PlaneTicketReplyStatus, actor: Member, footer: String) {
        val reply = open.reply
        reply.status = status
        reply.handledByDiscordIdLong = actor.idLong
        reply.handledAt = utcNow()
        replyRepository.save(reply)
        val threadId = reply.threadId ?: return
        val messageId = reply.messageId ?: return
        val thread = channels.guild.getThreadChannelById(threadId) ?: return
        thread.editMessageComponentsById(messageId, TicketPlaneProposalView.container(bot, reply, open.ticket, open.link, open = false, footer = footer))
            .useComponentsV2()
            .queue(null) { logger.warn("Proposal {} not updated: {}", reply.id, it.message) }
    }
}
