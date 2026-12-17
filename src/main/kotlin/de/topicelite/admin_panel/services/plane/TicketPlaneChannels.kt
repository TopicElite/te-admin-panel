package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.services.TicketService
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.entities.PlaneTicketLink
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import org.slf4j.Logger

/** Discord output of the ticket handover: internal thread and messages in the ticket channel. */
internal class TicketPlaneChannels(
    private val discordGateway: DiscordGateway,
    private val ticketService: TicketService,
    private val ticketRepository: TicketRepository,
    private val templates: DiscordTemplateService,
    private val logger: Logger,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    val guild: Guild get() = discordGateway.requireGuild()

    /**
     * Internal thread via [TicketService.openInternThread] (creates or reopens it). The person handing
     * over and the assignees are added, the ticket's creator never.
     */
    fun ensureInternalThread(ticket: Ticket, actor: Member?): ThreadChannel? {
        val thread = runCatching { ticketService.openInternThread(ticket, actor) }
            .onFailure { logger.warn("Ticket #{}: internal thread not created: {}", ticket.number, it.message) }
            .getOrNull() ?: return null
        val claimer = ticket.claimedBy?.discordIdLong?.let { guild.getMemberById(it) }
        if (claimer != null && claimer.idLong != actor?.idLong) ticketService.addInternMember(ticket, thread, claimer)
        return thread
    }

    /** Existing internal thread, without creating one. */
    fun existingInternalThread(ticket: Ticket): ThreadChannel? = ticketService.existingInternThread(ticket)

    /** One line into the internal thread, if the channel still exists. */
    fun line(link: PlaneTicketLink, text: String) {
        val ticket = ticketRepository.findById(link.ticketId).orElse(null) ?: return
        if (ticket.status == TicketStatus.DELETED) return
        val thread = existingInternalThread(ticket) ?: return
        thread.sendMessage(text.take(Message.MAX_CONTENT_LENGTH)).setAllowedMentions(emptyList()).queue(null) { }
    }

    /** Message in the ticket channel from a template with the sender's name; pings only the opener. */
    fun sendAsTeam(channel: MessageChannel, ticket: Ticket, kind: DiscordMessageKind, values: Map<String, String>, complete: Boolean = false) {
        val action = channel.sendMessage("")
            .useComponentsV2()
            .setComponents(templates.container(kind, values + ("player.mention" to "<@${ticket.openedBy.discordIdLong}>")))
            .setAllowedMentions(emptyList())
            .mentionUsers(ticket.openedBy.discordIdLong)
        if (complete) action.complete() else action.queue(null) { logger.warn("Ticket #{}: message not sent: {}", ticket.number, it.message) }
    }
}
