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

/** Discord-Ausgaben der Ticket-Übergabe: interner Thread und Nachrichten im Ticketkanal. */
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
     * Interner Thread über [TicketService.openInternThread] (legt ihn an oder öffnet ihn wieder).
     * Übergebende und Bearbeiter kommen dazu, der Ersteller des Tickets nie.
     */
    fun ensureInternalThread(ticket: Ticket, actor: Member?): ThreadChannel? {
        val thread = runCatching { ticketService.openInternThread(ticket, actor) }
            .onFailure { logger.warn("Ticket #{}: internal thread not created: {}", ticket.number, it.message) }
            .getOrNull() ?: return null
        val claimer = ticket.claimedBy?.discordIdLong?.let { guild.getMemberById(it) }
        if (claimer != null && claimer.idLong != actor?.idLong) ticketService.addInternMember(ticket, thread, claimer)
        return thread
    }

    /** Vorhandener interner Thread, ohne einen anzulegen. */
    fun existingInternalThread(ticket: Ticket): ThreadChannel? = ticketService.existingInternThread(ticket)

    /** Eine Zeile in den internen Thread, wenn es den Kanal noch gibt. */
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
