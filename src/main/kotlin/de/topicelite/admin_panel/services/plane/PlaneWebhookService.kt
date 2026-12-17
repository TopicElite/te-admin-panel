package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.entities.PlaneBugLink
import de.topicelite.admin_panel.repositories.PlaneBugLinkRepository
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import net.dv8tion.jda.api.entities.channel.forums.ForumTag
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Mirrors Plane events into the bug report's Discord thread and passes them on to [TicketPlaneService].
 * **Plane leads**, Discord displays: a tag set by hand is overwritten on the next event.
 */
@Service
class PlaneWebhookService(
    private val planeConfig: PlaneConfig,
    private val planeBugLinkRepository: PlaneBugLinkRepository,
    private val planeApiService: PlaneApiService,
    private val ticketPlaneService: TicketPlaneService,
    private val discordGateway: DiscordGateway,
    private val bot: BotTexts,
) {

    private val logger = LoggerFactory.getLogger(PlaneWebhookService::class.java)

    fun handle(
        event: String,
        action: String,
        issueId: String?,
        field: String?,
        oldValue: Any?,
        newValue: Any?,
        actorName: String?,
        actorId: String?,
        commentHtml: String?,
    ) {
        if (issueId.isNullOrBlank()) return
        if (isOwnComment(event, actorId)) return
        notifyTickets(event, action, issueId, field, oldValue, newValue, actorName, commentHtml)

        val link = planeBugLinkRepository.findByPlaneIssueId(issueId) ?: return
        val thread = bugThread(link, issueId) ?: return
        val actor = actorName?.takeIf { it.isNotBlank() } ?: bot.get("bot.plane.unknown-actor")
        when {
            event == "issue_comment" && action == "created" -> postComment(thread, actor, commentHtml)
            event != "issue" || action != "updated" -> return
            field == "state" || field == "state_id" -> handleStateChange(thread, link, actor, newValue)
            field == "assignees" || field == "assignee_ids" -> handleAssigneeChange(thread, actor, oldValue, newValue)
            field == "priority" -> postPriority(thread, actor, newValue)
        }
    }

    /**
     * ⚠️ A comment taken over from Discord promptly comes back as a webhook; without this guard every
     * message would be quoted in its own thread. Our own state changes (deploy feedback) pass.
     */
    private fun isOwnComment(event: String, actorId: String?): Boolean =
        event == "issue_comment" && actorId != null && actorId == planeApiService.resolveSelfUserId()

    /** Independent of the bug forum: an item can have both. */
    private fun notifyTickets(event: String, action: String, issueId: String, field: String?, oldValue: Any?, newValue: Any?,
                              actorName: String?, commentHtml: String?) {
        try {
            ticketPlaneService.onWebhook(event, action, issueId, field, oldValue, newValue, actorName, commentHtml)
        } catch (ex: Exception) {
            logger.warn("Ticket feedback for {} failed: {}", issueId, ex.message)
        }
    }

    private fun bugThread(link: PlaneBugLink, issueId: String): ThreadChannel? {
        val guild = discordGateway.guildOrSkip("Plane feedback into the bug thread") ?: return null
        return guild.jda.getThreadChannelById(link.discordThreadIdLong) ?: run {
            logger.warn("Thread {} for work item {} not found", link.discordThreadIdLong, issueId)
            null
        }
    }

    private fun postComment(thread: ThreadChannel, actor: String, commentHtml: String?) {
        val text = htmlToPlain(commentHtml)
        if (text.isBlank()) return
        thread.sendMessage(bot.get("bot.plane.bug.comment", actor, text.take(COMMENT_QUOTE_MAX).replace("\n", "\n> "))).queue()
    }

    private fun postPriority(thread: ThreadChannel, actor: String, newValue: Any?) {
        val priority = PlaneWebhookValues.first(newValue)
        if (priority.isNotBlank()) thread.sendMessage(bot.get("bot.plane.bug.priority", actor, priority)).queue()
    }

    private fun handleStateChange(thread: ThreadChannel, link: PlaneBugLink, actor: String, newValue: Any?) {
        val raw = PlaneWebhookValues.first(newValue)
        if (raw.isBlank()) return
        val stateName = if (PlaneWebhookValues.looksLikeUuid(raw)) {
            planeApiService.resolveStateName(link.planeProjectId, raw) ?: return
        } else {
            raw
        }

        thread.sendMessage(bot.get("bot.plane.bug.state", actor, stateName)).queue()
        applyStateTag(thread, stateName)

        if (planeConfig.archiveStates.any { it.equals(stateName, ignoreCase = true) }) {
            thread.sendMessage(bot.get("bot.plane.bug.closed", stateName))
                .queue { thread.manager.setArchived(true).queue() }
        }
    }

    /** Assigning and unassigning use the same field; comparing the lists shows what happened. */
    private fun handleAssigneeChange(thread: ThreadChannel, actor: String, oldValue: Any?, newValue: Any?) {
        val before = PlaneWebhookValues.strings(oldValue).toSet()
        val after = PlaneWebhookValues.strings(newValue).toSet()

        (after - before).mapNotNull { displayName(it) }.forEach {
            thread.sendMessage(bot.get("bot.plane.bug.assigned", actor, it)).queue()
        }
        (before - after).mapNotNull { displayName(it) }.forEach {
            thread.sendMessage(bot.get("bot.plane.bug.unassigned", actor, it)).queue()
        }
    }

    private fun displayName(value: String): String? =
        if (PlaneWebhookValues.looksLikeUuid(value)) planeApiService.resolveMemberName(value) else value.takeIf { it.isNotBlank() }

    /** Replaces only the state tag; project and other tags stay. */
    private fun applyStateTag(thread: ThreadChannel, stateName: String) {
        val targetName = planeConfig.stateTags.entries
            .firstOrNull { it.key.equals(stateName, ignoreCase = true) }?.value
            ?: run {
                // Do not return silently, otherwise the tag never changes and nobody learns why.
                logger.warn(
                    "No tag mapping for state '{}' — known states: {}",
                    stateName, planeConfig.stateTags.keys,
                )
                return
            }

        val available: List<ForumTag> = thread.parentChannel.asForumChannel().availableTags
        val target = available.firstOrNull { it.name == targetName } ?: run {
            logger.warn("Forum tag '{}' does not exist — state '{}' stays untagged", targetName, stateName)
            return
        }

        val managed = planeConfig.managedTagNames()
        val kept = thread.appliedTags.filter { it.name !in managed }
        val newTags = (kept + target).distinctBy { it.id }
        thread.manager.setAppliedTags(newTags.take(MAX_FORUM_TAGS)).queue(
            {},
            { ex -> logger.warn("Could not set tag: {}", ex.message) },
        )
    }

    companion object {
        private const val COMMENT_QUOTE_MAX = 1500

        /** Discord's limit per forum post. */
        private const val MAX_FORUM_TAGS = 5

        /** Only paragraphs and line breaks from the Plane editor; not worth an HTML library. */
        fun htmlToPlain(html: String?): String {
            if (html.isNullOrBlank()) return ""
            return html
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("(?i)</p\\s*>"), "\n")
                .replace(Regex("<[^>]*>"), "")
                .replace("&nbsp;", " ")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .lines().joinToString("\n") { it.trim() }
                .trim()
        }
    }
}
