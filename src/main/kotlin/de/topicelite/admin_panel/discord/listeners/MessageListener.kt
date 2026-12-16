package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.services.TicketService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.support.SupportActivityService
import net.dv8tion.jda.api.entities.channel.ChannelType
import net.dv8tion.jda.api.events.message.MessageReceivedEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.springframework.stereotype.Component

/** Tickets (auto-close, team reply) and support activity (message counter); each part only while its module is on. */
@BelongsToModule("panel")
@Component
class MessageListener(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val supportActivityService: SupportActivityService,
    private val userService: UserService,
    private val webUserService: WebUserService,
    private val ticketService: TicketService,
    private val modules: ModuleService,
) : ListenerAdapter() {

    override fun onMessageReceived(event: MessageReceivedEvent) {
        val ticket = ticketOf(event)
        if (ticket != null) {
            cancelAutoCloseOnOpenerReply(event, ticket)
            registerTeamReply(event, ticket)
        }
        if (!event.author.isBot && event.channel.type == ChannelType.TEXT && modules.isEnabled(PanelModules.SUPPORT_ACTIVITY)) {
            countSupportMessage(event, ticket)
        }
    }

    private fun ticketOf(event: MessageReceivedEvent): Ticket? =
        if (modules.isEnabled(PanelModules.TICKETS) && !event.author.isBot && event.channel.type == ChannelType.TEXT)
            ticketService.findByChannelId(event.channel.idLong)
        else null

    private fun cancelAutoCloseOnOpenerReply(event: MessageReceivedEvent, ticket: Ticket) {
        if (ticket.status == TicketStatus.AUTOCLOSE && ticket.openedBy.discordIdLong == event.author.idLong) {
            ticketService.cancelAutoClose(ticket)
        }
    }

    /** Nur die sendende Instanz — eine zweite mit demselben Bot würde sonst mit-claimen. */
    private fun registerTeamReply(event: MessageReceivedEvent, ticket: Ticket) {
        val member = event.member ?: return
        if (!discordGateway.sendsToDiscord() || !discordBindingService.isTeam(member)) return
        userService.getUserByDiscordIdLong(member.discordId)?.let { ticketService.registerTeamReply(ticket, member, it) }
    }

    /** Zählt Nachrichten aktiver Teammitglieder in offenen Tickets und den zusätzlichen Ticket-Kategorien. */
    private fun countSupportMessage(event: MessageReceivedEvent, ticket: Ticket?) {
        val countsAsTicket = ticket?.let { it.status != TicketStatus.CLOSED }
            ?: isExtraTicketCategory(event.channel.asTextChannel().parentCategoryIdLong)
        if (!countsAsTicket) return
        if (event.member?.let { m -> discordBindingService.isTeam(m) } == false) return

        val user = userService.getUserByDiscordIdLong(event.author.discordId) ?: return
        val webUser = webUserService.findByUserOrNull(user) ?: return
        if (webUser.blocked || !webUser.webUserActive) return
        supportActivityService.incrementTicketMessageCount(webUser)
    }

    private fun isExtraTicketCategory(categoryId: Long): Boolean =
        categoryId in discordBindingService.boundChannels()[ChannelBindingEvent.TICKET_ACTIVITY_CATEGORIES].orEmpty()
}
