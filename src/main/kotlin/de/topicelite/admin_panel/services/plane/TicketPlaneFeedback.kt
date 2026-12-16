package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.PlaneTicketLink
import de.topicelite.admin_panel.entities.PlaneTicketReply
import de.topicelite.admin_panel.entities.PlaneTicketReplyKind
import de.topicelite.admin_panel.entities.PlaneTicketReplyStatus
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.repositories.PlaneTicketLinkRepository
import de.topicelite.admin_panel.repositories.PlaneTicketReplyRepository
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import org.slf4j.Logger
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Rückkanal Plane → Ticket: Status, Zuweisungen und Kommentare als Zeile in den internen Thread, bei
 * Deployed / Auf Dem Live / Ablehnung ein Antwortvorschlag. Alles läuft auf dem eigenen Thread
 * `ticket-plane`, deshalb sind `complete()`-Aufrufe erlaubt.
 */
internal class TicketPlaneFeedback(
    private val planeConfig: PlaneConfig,
    private val planeApiService: PlaneApiService,
    private val linkRepository: PlaneTicketLinkRepository,
    private val replyRepository: PlaneTicketReplyRepository,
    private val ticketRepository: TicketRepository,
    private val notificationService: NotificationService,
    private val txAdminService: TxAdminService,
    private val serverRoles: GameServerRoles,
    private val channels: TicketPlaneChannels,
    private val logger: Logger,
    private val bot: BotTexts,
) {
    private companion object {
        /** Plane meldet eine Zuweisung zweimal (`assignees`/`assignee_ids`). */
        const val ASSIGNMENT_DEDUP_MILLIS = 2 * 60 * 1000L
        const val COMMENT_QUOTE_MAX = 1500
        val STATE_FIELDS = setOf("state", "state_id")
        val ASSIGNEE_FIELDS = setOf("assignees", "assignee_ids")
    }

    private val executor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "ticket-plane").apply { isDaemon = true }
    }

    /** Arbeitselement → letzter Akteur, solange eine Statusprüfung ansteht. */
    private val pendingStateChecks = ConcurrentHashMap<String, String>()

    private val recentAssignments = ConcurrentHashMap<String, Long>()

    fun onWebhook(event: String, action: String, issueId: String, field: String?, oldValue: Any?, newValue: Any?,
                  actorName: String?, commentHtml: String?) {
        if (!planeConfig.apiReady()) return
        val links = linkRepository.findAllByPlaneIssueIdAndResolvedAtIsNull(issueId)
        if (links.isEmpty()) return
        val actor = actorName?.takeIf { it.isNotBlank() } ?: bot.get("bot.plane.unknown-actor")
        when {
            event == "issue" && action == "deleted" -> executor.execute { safe { resolveLinks(links, bot.get("bot.plane.feedback.deleted")) } }
            event == "issue_comment" && action == "created" -> quoteComment(links, actor, commentHtml)
            event != "issue" || action != "updated" -> Unit
            field != null && field in STATE_FIELDS -> scheduleStateCheck(issueId, actor)
            field != null && field in ASSIGNEE_FIELDS -> executor.execute { safe { handleAssignees(links, issueId, actor, oldValue, newValue) } }
        }
    }

    private fun quoteComment(links: List<PlaneTicketLink>, actor: String, commentHtml: String?) {
        val text = PlaneWebhookService.htmlToPlain(commentHtml)
        if (text.isBlank()) return
        executor.execute {
            safe {
                links.forEach {
                    channels.line(it, bot.get("bot.plane.feedback.comment", it.issueKey, actor, text.take(COMMENT_QUOTE_MAX).replace("\n", "\n> ")))
                }
            }
        }
    }

    /** Plane schickt `state` und `state_id` getrennt; die erste Meldung plant die Prüfung. */
    private fun scheduleStateCheck(issueId: String, actor: String) {
        if (pendingStateChecks.put(issueId, actor) == null) {
            executor.schedule(Runnable { safe { runStateCheck(issueId) } }, TicketPlaneService.STATE_DEBOUNCE_S, TimeUnit.SECONDS)
        }
    }

    private fun safe(block: () -> Unit) = try {
        block()
    } catch (e: Exception) {
        logger.warn("Ticket feedback from Plane failed: {}", e.message, e)
    }

    private fun handleAssignees(links: List<PlaneTicketLink>, issueId: String, actor: String, oldValue: Any?, newValue: Any?) {
        val now = System.currentTimeMillis()
        recentAssignments.entries.removeIf { now - it.value > ASSIGNMENT_DEDUP_MILLIS }
        val before = PlaneWebhookValues.strings(oldValue).toSet()
        val after = PlaneWebhookValues.strings(newValue).toSet()
        val changes = (after - before).map { it to true } + (before - after).map { it to false }
        changes.forEach { (user, added) ->
            if (recentAssignments.putIfAbsent("$issueId|$user|$added", now) != null) return@forEach
            val name = if (PlaneWebhookValues.looksLikeUuid(user)) planeApiService.resolveMemberName(user) ?: return@forEach else user
            links.forEach { channels.line(it, bot.get(if (added) "bot.plane.feedback.assigned" else "bot.plane.feedback.unassigned", it.issueKey, actor, name)) }
        }
    }

    /** Nach dem Sammeln den aktuellen Status lesen; kurze Zwischenstände gehen bewusst unter. */
    private fun runStateCheck(issueId: String) {
        val actor = pendingStateChecks.remove(issueId) ?: bot.get("bot.plane.unknown-actor")
        val links = linkRepository.findAllByPlaneIssueIdAndResolvedAtIsNull(issueId)
        if (links.isEmpty()) return
        val projectId = links.first().planeProjectId
        val issue = readIssueOrResolve(links, projectId, issueId) ?: return
        val state = planeApiService.projectStates(projectId).firstOrNull { it.id == issue.state } ?: return
        links.forEach { link ->
            if (link.lastNotifiedState == state.name) return@forEach
            link.lastNotifiedState = state.name
            linkRepository.save(link)
            notifyState(link, state, actor)
        }
    }

    private fun readIssueOrResolve(links: List<PlaneTicketLink>, projectId: String, issueId: String): PlaneApiService.IssueRef? =
        try {
            planeApiService.getIssue(projectId, issueId)
        } catch (e: HttpClientErrorException) {
            if (e.statusCode.value() != HttpStatus.NOT_FOUND.value() && e.statusCode.value() != HttpStatus.FORBIDDEN.value()) throw e
            resolveLinks(links, bot.get("bot.plane.feedback.unreadable"))
            null
        }

    private fun kindOf(state: PlaneApiService.StateEntry): PlaneTicketReplyKind? = when {
        state.name.equals(planeConfig.deployStates.deployed ?: "", ignoreCase = true) -> PlaneTicketReplyKind.DEPLOYED
        state.name.equals(planeConfig.deployStates.live ?: "", ignoreCase = true) -> PlaneTicketReplyKind.LIVE
        state.group == PlaneApiService.CANCELLED_GROUP -> PlaneTicketReplyKind.REJECTED
        else -> null
    }

    private fun notifyState(link: PlaneTicketLink, state: PlaneApiService.StateEntry, actor: String) {
        val ticket = ticketRepository.findById(link.ticketId).orElse(null) ?: return
        val kind = kindOf(state)
        val channelExists = ticket.status != TicketStatus.DELETED && channels.guild.getTextChannelById(ticket.textChannelId) != null
        if (channelExists) {
            val thread = channels.ensureInternalThread(ticket, null) ?: return
            thread.sendMessage(bot.get("bot.plane.feedback.state", link.issueKey, state.name, actor)).setAllowedMentions(emptyList()).complete()
            if (kind != null) postProposal(link, ticket, thread, kind)
        } else if (kind == PlaneTicketReplyKind.LIVE) {
            notifyLiveAfterDeletion(link, ticket)
        }
    }

    /** Kanal gelöscht: der Spieler hört nur noch „Auf Dem Live“, automatisch und einmal. */
    private fun notifyLiveAfterDeletion(link: PlaneTicketLink, ticket: Ticket) {
        val alreadySent = replyRepository.findAllByLinkIdOrderByCreatedAtAsc(link.id!!)
            .any { it.kind == PlaneTicketReplyKind.LIVE && it.status == PlaneTicketReplyStatus.AUTO }
        if (alreadySent) return
        val text = TicketPlaneService.proposalText(bot, PlaneTicketReplyKind.LIVE, liveSince(), channelOpen = false)
        val sent = notificationService.sendSanctionInformationToUser(
            ticket.openedBy.discordId, DiscordMessageKind.NOTICE_TICKET_REPLY,
            mapOf("ticket.number" to ticket.number.toString(), "message" to text), withAppeal = false,
        )
        if (!sent) return
        replyRepository.save(PlaneTicketReply(linkId = link.id!!, kind = PlaneTicketReplyKind.LIVE, text = text,
            status = PlaneTicketReplyStatus.AUTO, handledAt = utcNow()))
        logger.info("Ticket #{} ({}): player notified automatically about live release", ticket.number, link.issueKey)
    }

    private fun liveSince(): LocalTime? =
        runCatching { serverRoles.server(ServerRole.DEPLOY_TARGET)?.let(txAdminService::serverStartedAt) }.getOrNull()
            ?.let { LocalDateTime.ofInstant(it, SystemTime.zone()).toLocalTime() }

    private fun postProposal(link: PlaneTicketLink, ticket: Ticket, thread: ThreadChannel, kind: PlaneTicketReplyKind) {
        val liveSince = if (kind == PlaneTicketReplyKind.LIVE) liveSince() else null
        val text = TicketPlaneService.proposalText(bot, kind, liveSince, TicketPlaneService.isOpenForPlayer(ticket.status))
        val reply = replyRepository.save(PlaneTicketReply(linkId = link.id!!, kind = kind, text = text, threadId = thread.idLong))
        val message = thread.sendMessage("")
            .useComponentsV2()
            .setComponents(TicketPlaneProposalView.container(bot, reply, ticket, link, open = true))
            .setAllowedMentions(emptyList())
            .complete()
        reply.messageId = message.idLong
        replyRepository.save(reply)
    }

    private fun resolveLinks(links: List<PlaneTicketLink>, why: String) {
        links.forEach { link ->
            link.resolvedAt = utcNow()
            linkRepository.save(link)
            channels.line(link, bot.get("bot.plane.feedback.unlinked", link.issueKey, why))
        }
    }
}
