package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback

internal fun Ticket.isClosed(): Boolean = status == TicketStatus.CLOSED || status == TicketStatus.DELETED

internal fun Ticket.isOpenedBy(discordId: DiscordId): Boolean = openedBy.discordIdLong == discordId.value

/**
 * Ticket of an interaction including the permission check (category permission, where allowed also the
 * creator). Every function replies ephemerally itself on `null`. Modals check again: between opening and
 * submitting, the ticket may have been deleted or the role revoked.
 */
internal class TicketGuard(
    private val ticketService: TicketService,
    private val ticketRepository: TicketRepository,
    private val permissions: TicketPermissionService,
    private val bot: BotTexts,
) {
    /** Command or modal in the ticket channel. */
    fun forCommand(event: IReplyCallback, channelId: Long, allowCreator: Boolean): Ticket? =
        check(event, ticketService.findByChannelId(channelId), allowCreator, bot.get("bot.tickets.no-ticket"), bot.get("bot.tickets.not-allowed.command"))

    /** Button on a ticket message (channel ID in the button ID). */
    fun forButton(event: IReplyCallback, channelId: Long, allowCreator: Boolean = false): Ticket? =
        check(event, ticketService.findByChannelId(channelId), allowCreator, bot.get("bot.tickets.not-found"), bot.get("bot.tickets.not-allowed.action"))

    /** "Cancel" on the close request: the team, while the request is pending. */
    fun forCloseRequestByTeam(event: IReplyCallback, ticketId: Long): Ticket? {
        val ticket = check(event, byId(ticketId), false, bot.get("bot.tickets.not-found"), bot.get("bot.tickets.not-allowed.action"))
            ?: return null
        return pendingCloseRequest(event, ticket)
    }

    /**
     * Confirming or rejecting the close request: only the creator, not via the category permission.
     * The buttons stay on the old request; after cancel or rejection they no longer count.
     */
    fun forCloseRequestByCreator(event: IReplyCallback, ticket: Ticket?, missingText: String, refusal: String): Ticket? {
        if (ticket == null) return refuse(event, missingText)
        if (!ticket.isOpenedBy(event.user.discordId)) return refuse(event, refusal)
        return pendingCloseRequest(event, ticket)
    }

    fun byId(ticketId: Long): Ticket? = ticketRepository.findById(ticketId).orElse(null)

    private fun pendingCloseRequest(event: IReplyCallback, ticket: Ticket): Ticket? =
        if (ticket.status == TicketStatus.CLOSEREQUEST) ticket else refuse(event, bot.get("bot.tickets.no-close-request"))

    private fun check(event: IReplyCallback, ticket: Ticket?, allowCreator: Boolean, missingText: String, refusal: String): Ticket? {
        if (ticket == null) return refuse(event, missingText)
        val isCreator = allowCreator && ticket.isOpenedBy(event.user.discordId)
        if (!isCreator && !permissions.hasCategoryPermission(event.member!!, ticket.category)) return refuse(event, refusal)
        return ticket
    }

    private fun refuse(event: IReplyCallback, text: String): Ticket? {
        event.replyEphemeral(text)
        return null
    }
}
