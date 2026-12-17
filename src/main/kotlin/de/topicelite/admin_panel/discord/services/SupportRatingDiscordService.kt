package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.SupportRatingSource
import de.topicelite.admin_panel.enums.SupportRatingTag
import de.topicelite.admin_panel.enums.TicketRatingMode
import de.topicelite.admin_panel.services.support.SupportRatingService
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit
import java.util.function.Consumer

/**
 * Discord side of the support ratings: private thread in the `SANCTION_USER_NOTIFY` channel, the
 * message with the star buttons, the rating form (modal), reminders and deleting the thread.
 *
 * Deliberately without `@Transactional`: the Discord calls run asynchronously (`queue`), the DB steps
 * live individually in [SupportRatingService].
 */
@Service
class SupportRatingDiscordService(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val supportRatingService: SupportRatingService,
    private val templates: DiscordTemplateService,
    private val bot: BotTexts,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = LoggerFactory.getLogger(SupportRatingDiscordService::class.java)

    companion object {
        const val STAR_PREFIX = "support_rating_star-"
        const val COMMENT_PREFIX = "support_rating_comment-"
        const val DONE_PREFIX = "support_rating_done-"
        const val DECLINE_PREFIX = "support_rating_decline-"
        const val MODAL_PREFIX = "support_rating_modal-"

        private const val THREAD_NAME_MAX = 100
    }

    /**
     * A player left a support channel: creates the request and the thread. Nothing happens if no team
     * member was in the channel, a request already exists, or the player is a team member.
     */
    fun requestRating(channelIdLong: Long, member: Member) {
        if (!discordGateway.sendsToDiscord()) return
        if (member.user.isBot) return
        if (discordBindingService.isTeam(member)) return
        discordBindingService.textChannel(ChannelBindingEvent.SANCTION_USER_NOTIFY) ?: return

        val rating = runCatching {
            supportRatingService.createRequest(channelIdLong, member.discordId, member.effectiveName)
        }.onFailure {
            logger.error("Could not create rating request for {}", member.idLong, it)
        }.getOrNull() ?: return
        openThread(rating, member, bot.get("bot.support.rating.thread-voice", member.effectiveName))
    }

    /**
     * A ticket was closed: one request and one thread per rating player.
     *
     * - Category mode `OFF` -> nothing. `PERSONAL` -> counts for the team member the ticket is assigned to
     *   (no assignment, no request). `TEAM` -> counts for the category, provided a team member replied.
     * - The opener and added people may rate, but never team members.
     */
    fun requestTicketRatings(ticket: Ticket) {
        if (!discordGateway.sendsToDiscord()) return
        val ticketId = ticket.id ?: return
        val claimer: DiscordId? = when (ticket.category.ratingMode) {
            TicketRatingMode.OFF -> return
            TicketRatingMode.PERSONAL -> DiscordId.orNull(ticket.claimedBy?.discordIdLong) ?: return
            TicketRatingMode.TEAM -> if (ticket.teamReplied) null else return
        }
        ratingPlayers(ticket).forEach { member ->
            val rating = runCatching {
                supportRatingService.createTicketRequest(
                    ticketId = ticketId,
                    ticketNumber = ticket.number,
                    ticketCategory = ticket.category.label,
                    channelIdLong = ticket.textChannelId,
                    player = member.discordId,
                    playerName = member.effectiveName,
                    supporter = claimer,
                )
            }.onFailure {
                logger.error("Could not create ticket rating request for {}", member.idLong, it)
            }.getOrNull() ?: return@forEach
            openThread(rating, member, bot.get("bot.support.rating.thread-ticket", member.effectiveName))
        }
    }

    /** Opener and added people still on the server, without bots and team members. */
    private fun ratingPlayers(ticket: Ticket): List<Member> =
        (listOf(ticket.openedBy.discordIdLong) + ticket.additionalUserIds).distinct()
            .mapNotNull { guild.getMemberById(it) }
            .filter { !it.user.isBot && !discordBindingService.isTeam(it) }

    private fun openThread(rating: SupportRating, member: Member, title: String) {
        val ratingId = rating.id ?: return
        val textChannel = discordBindingService.textChannel(ChannelBindingEvent.SANCTION_USER_NOTIFY)
        if (textChannel == null) {
            supportRatingService.markThreadClosed(ratingId)
            return
        }

        textChannel.createThreadChannel(title.take(THREAD_NAME_MAX), true)
            // The default would be shorter than the 3-day deadline; an archived thread would drop out of the cache.
            .setAutoArchiveDuration(ThreadChannel.AutoArchiveDuration.TIME_1_WEEK)
            .queue({ thread ->
                supportRatingService.attachThread(ratingId, thread.idLong)
                thread.addThreadMember(member).queue()
                thread.sendMessage("")
                    .useComponentsV2()
                    .setComponents(buildMessage(rating))
                    .queue { message -> supportRatingService.attachMessage(ratingId, message.idLong) }
            }, { error ->
                logger.error("Could not create rating thread for {}", member.idLong, error)
                supportRatingService.markThreadClosed(ratingId)
            })
    }

    /**
     * The message in the thread, with or without chosen stars depending on the state. [finished] = form
     * submitted or "Done": summary, all buttons disabled (the thread is about to be deleted).
     */
    fun buildMessage(rating: SupportRating, finished: Boolean = false): Container {
        val kind = if (rating.source == SupportRatingSource.TICKET) DiscordMessageKind.RATING_TICKET else DiscordMessageKind.RATING_VOICE
        // Names instead of mentions: a mention would pull the team member into the private thread.
        val supporters = supportRatingService.getSupporterDiscordIds(rating)
            .mapNotNull { guild.getMemberById(it)?.effectiveName }
        val values = mapOf(
            "player.mention" to "<@${rating.playerDiscordIdLong}>",
            "ticket.label" to ticketLabel(rating),
            "supporters" to supporters.joinToString(", "),
            "deadline" to if (finished) "" else "<t:${deadlineEpoch(rating)}:R>",
        )
        val extras = listOfNotNull(
            stateText(rating, finished).takeIf { it.isNotEmpty() }?.let { TextDisplay.of(it) },
            Separator.createDivider(Separator.Spacing.SMALL),
            ActionRow.of(starButtons(rating, finished)),
            ActionRow.of(actionButtons(rating, finished)),
        )
        return templates.container(kind, values, extras)
    }

    private fun ticketLabel(rating: SupportRating): String =
        "#" + (rating.ticketNumber?.toString()?.padStart(4, '0') ?: "?") +
            (rating.ticketCategory?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")

    private fun deadlineEpoch(rating: SupportRating): Long =
        rating.createdAt.plusHours(supportRatingService.expiryHours()).let(SystemTime::toInstant).epochSecond

    /** Chosen rating; [finished] = form submitted or "Done" (the thread is about to be deleted). */
    private fun stateText(rating: SupportRating, finished: Boolean): String = buildString {
        val stars = rating.stars
        if (stars != null) {
            append(bot.get("bot.support.rating.state.stars", "⭐".repeat(stars), stars, SupportRatingModal.MAX_STARS))
            rating.resolution?.let { append("\n").append(bot.get("bot.support.rating.state.resolved", bot.get(UiMessage(it.labelKey)))) }
            SupportRatingTag.parse(rating.tags).takeIf { it.isNotEmpty() }
                ?.let { tags -> append("\n").append(bot.get("bot.support.rating.state.tags", tags.joinToString(", ") { bot.get(UiMessage(it.labelKey)) })) }
            if (!rating.comment.isNullOrBlank()) append("\n").append(bot.get("bot.support.rating.state.comment-saved"))
            if (!finished) append("\n").append(bot.get("bot.support.rating.state.can-change"))
        }
        if (finished) append("\n\n").append(bot.get("bot.support.rating.state.thanks"))
    }.trim()

    private fun starButtons(rating: SupportRating, finished: Boolean): List<Button> = (1..SupportRatingModal.MAX_STARS).map { n ->
        val id = "$STAR_PREFIX${rating.id}-$n"
        val label = "$n ⭐"
        val button = if (rating.stars == n) Button.success(id, label) else Button.secondary(id, label)
        button.withDisabled(finished)
    }

    /** Without stars: details locked, "Do not rate" open; with stars: details and "Done". */
    private fun actionButtons(rating: SupportRating, finished: Boolean): List<Button> {
        val id = rating.id
        return if (rating.stars == null) listOf(
            Button.primary("$COMMENT_PREFIX$id", bot.get("bot.support.rating.button.details")).asDisabled(),
            Button.danger("$DECLINE_PREFIX$id", bot.get("bot.support.rating.button.decline")).withDisabled(finished),
        ) else listOf(
            Button.primary("$COMMENT_PREFIX$id", bot.get("bot.support.rating.button.details")).withDisabled(finished),
            Button.success("$DONE_PREFIX$id", bot.get("bot.support.rating.button.done")).withDisabled(finished),
        )
    }

    /**
     * Updates the thread message via `editMessageById`, not through the interaction, whose only reply on a
     * star click is already the modal. Errors are only logged (the thread may be deleted by now).
     */
    fun updateMessage(rating: SupportRating, finished: Boolean = false) {
        if (!discordGateway.sendsToDiscord()) return
        val messageId = rating.messageIdLong ?: return
        val thread = findThread(rating) ?: return
        val onError = Consumer<Throwable> {
            logger.warn("Could not update rating message {}: {}", messageId, it.message)
        }
        thread.editMessageComponentsById(messageId, buildMessage(rating, finished))
            .useComponentsV2()
            .queue(null, onError)
    }

    /** `false` = thread not found (any more). */
    fun sendReminder(rating: SupportRating, stage: Int): Boolean {
        val thread = findThread(rating) ?: return false
        val lead = bot.get(if (stage >= SupportRatingService.REMINDER_COUNT) "bot.support.rating.reminder.last" else "bot.support.rating.reminder.lead")
        val mention = "<@${rating.playerDiscordIdLong}>"
        val deadline = "<t:${deadlineEpoch(rating)}:R>"
        thread.sendMessage(
            if (rating.source == SupportRatingSource.TICKET) bot.get("bot.support.rating.reminder.ticket", mention, lead, deadline)
            else bot.get("bot.support.rating.reminder.voice", mention, lead, deadline)
        ).queue()
        return true
    }

    fun findThread(rating: SupportRating): ThreadChannel? =
        rating.threadIdLong?.let { guild.getThreadChannelById(it) }

    /** A thread missing from the cache only means something while JDA is connected. */
    fun isConnected(): Boolean = guild.jda.status == JDA.Status.CONNECTED

    fun deleteThread(rating: SupportRating, delaySeconds: Long = 0) {
        if (!discordGateway.sendsToDiscord()) return
        val thread = findThread(rating) ?: return
        val onError = Consumer<Throwable> {
            logger.warn("Could not delete rating thread {}: {}", thread.idLong, it.message)
        }
        if (delaySeconds > 0) thread.delete().queueAfter(delaySeconds, TimeUnit.SECONDS, null, onError)
        else thread.delete().queue(null, onError)
    }
}
