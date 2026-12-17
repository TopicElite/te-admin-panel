package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.entities.TicketCategory
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.IPermissionHolder
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import org.slf4j.LoggerFactory

/** Permissions in the ticket channel: creator, added users/roles and category roles. Built by [TicketService]. */
internal class TicketChannelAccess(private val guild: () -> Guild) {
    private val logger = LoggerFactory.getLogger(TicketService::class.java)

    /** Creator and added users/roles can see and write in the channel ([visible]) or no longer. */
    fun setParticipantAccess(channel: TextChannel, ticket: Ticket, visible: Boolean, logPrefix: String) {
        val mode = if (visible) "Grant" else "Deny"
        fun change(holder: IPermissionHolder, what: String, id: Long) {
            setAccess(channel, holder, visible)
                .queue(null) { logger.warn("$logPrefix: $mode override for $what $id failed: ${it.message}") }
        }
        val opener = guild().getMemberById(ticket.openedBy.discordIdLong)
        if (opener == null) {
            logger.warn("$logPrefix: Opener ${ticket.openedBy.discordIdLong} not found in guild member cache — VIEW_CHANNEL $mode skipped for ticket #${ticket.number}")
        } else {
            change(opener, "Opener", opener.idLong)
        }
        ticket.additionalRoleIds.forEach { roleId -> guild().getRoleById(roleId)?.let { change(it, "Role", roleId) } }
        ticket.additionalUserIds.forEach { userId -> guild().getMemberById(userId)?.let { change(it, "User", userId) } }
    }

    /** Sets the permissions of an added user or role; returns the mention, `null` if it no longer exists. */
    fun setTargetAccess(channel: TextChannel, targetId: Long, isRole: Boolean, visible: Boolean): String? {
        val (holder, mention) = target(targetId, isRole) ?: return null
        setAccess(channel, holder, visible).queue()
        return mention
    }

    private fun target(targetId: Long, isRole: Boolean): Pair<IPermissionHolder, String>? {
        if (isRole) return guild().getRoleById(targetId)?.let { it to it.asMention }
        return guild().getMemberById(targetId)?.let { it to it.asMention }
    }

    /** After moving to [newCategory]: its roles in, the old ones out, added ones stay. */
    fun applyCategory(channel: TextChannel, ticket: Ticket, newCategory: TicketCategory) {
        swapCategoryRoles(channel, ticket, newCategory)
        ticket.additionalRoleIds.forEach { roleId ->
            guild().getRoleById(roleId)?.let { channel.upsertPermissionOverride(it).grant(PARTICIPANT_PERMISSIONS).queue() }
        }
        ticket.additionalUserIds.forEach { userId ->
            guild().getMemberById(userId)?.let { channel.upsertPermissionOverride(it).grant(PARTICIPANT_PERMISSIONS).queue() }
        }
    }

    /** Roles of the old category are dropped unless they still apply (new category or added). */
    private fun swapCategoryRoles(channel: TextChannel, ticket: Ticket, newCategory: TicketCategory) {
        val rolesToRemove = ticket.category.permittedRoleIds - newCategory.permittedRoleIds - ticket.additionalRoleIds
        rolesToRemove.forEach { roleId ->
            val role = guild().getRoleById(roleId) ?: return@forEach
            channel.getPermissionOverride(role)?.delete()?.queue()
        }
        newCategory.permittedRoleIds.forEach { roleId ->
            val role = guild().getRoleById(roleId) ?: return@forEach
            channel.upsertPermissionOverride(role).grant(TicketService.TEAM_CHANNEL_PERMISSIONS).queue()
        }
    }

    private fun setAccess(channel: TextChannel, holder: IPermissionHolder, visible: Boolean) =
        channel.upsertPermissionOverride(holder).let { if (visible) it.grant(PARTICIPANT_PERMISSIONS) else it.deny(PARTICIPANT_PERMISSIONS) }

    private companion object {
        /** Permissions of creator and added users/roles in the ticket channel. */
        val PARTICIPANT_PERMISSIONS = listOf(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY)
    }
}
