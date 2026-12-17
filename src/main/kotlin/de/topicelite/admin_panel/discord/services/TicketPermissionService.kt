package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.entities.WebUser
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import org.springframework.stereotype.Service

@Service
class TicketPermissionService(
    private val discordGateway: DiscordGateway,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    fun hasCategoryPermission(member: Member, category: TicketCategory): Boolean =
        member.hasPermission(Permission.ADMINISTRATOR) || member.isOwner || hasCategoryRole(member, category)

    /** Ticket page `/tickets/<number>`: own permission `canViewTickets` plus the category role (as for the transcript). */
    fun canViewTicketPage(webUser: WebUser, ticket: Ticket): Boolean =
        webUser.administrator || (webUser.permissions.canViewTickets && memberHasCategoryRole(webUser, ticket))

    fun canViewTranscript(webUser: WebUser, ticket: Ticket): Boolean =
        webUser.administrator || (webUser.permissions.canViewTicketTranscripts && memberHasCategoryRole(webUser, ticket))

    private fun memberHasCategoryRole(webUser: WebUser, ticket: Ticket): Boolean =
        guild.getMemberById(webUser.user.discordIdLong)?.let { hasCategoryRole(it, ticket.category) } ?: false

    private fun hasCategoryRole(member: Member, category: TicketCategory): Boolean =
        member.roles.any { it.idLong in category.permittedRoleIds }
}
