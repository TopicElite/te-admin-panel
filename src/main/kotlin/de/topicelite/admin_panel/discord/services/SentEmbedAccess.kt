package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.repositories.TicketCategoryRepository
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.repositories.TicketSystemConfigRepository
import de.topicelite.admin_panel.discord.services.SentEmbedService.Outcome
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.database.EmbedChannelPermissionService
import net.dv8tion.jda.api.entities.channel.attribute.ICategorizableChannel
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel

/**
 * Permissions on "sent embeds": admins everywhere, otherwise `EmbedChannelPermission` for the channel;
 * the changelog channel additionally for everyone with `canManageDeployRequests`. System and ticket
 * channels are blocked for import. Built by [SentEmbedService].
 */
internal class SentEmbedAccess(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val embedChannelPermissionService: EmbedChannelPermissionService,
    private val ticketSystemConfigRepository: TicketSystemConfigRepository,
    private val ticketCategoryRepository: TicketCategoryRepository,
    private val ticketRepository: TicketRepository,
) {
    val changelogChannelId: Long? get() = discordBindingService.channel(ChannelBindingEvent.CHANGELOG)

    private val systemChannelIds: Set<Long>
        get() = discordBindingService.systemChannelIds() - setOfNotNull(changelogChannelId)

    fun canAccessChannel(webUser: WebUser, channelId: Long): Boolean =
        webUser.administrator
            || (channelId == changelogChannelId && webUser.permissions.canManageDeployRequests)
            || embedChannelPermissionService.hasPermissionForChannel(webUser, channelId)

    /** `null` = all channels (admin). */
    fun accessibleChannelIds(webUser: WebUser): Set<Long>? {
        if (webUser.administrator) return null
        val ids = embedChannelPermissionService.getPermissionsForUser(webUser).map { it.channelId }.toMutableSet()
        if (webUser.permissions.canManageDeployRequests) changelogChannelId?.let { ids += it }
        return ids
    }

    /** Ticket categories (open + closed), loaded once instead of per channel. */
    fun ticketCategoryIds(): Set<Long> {
        val ids = ticketCategoryRepository.findAll().map { it.discordCategoryId }.filter { it != 0L }.toMutableSet()
        ticketSystemConfigRepository.findAll().firstOrNull()?.closedCategoryId?.takeIf { it != 0L }?.let { ids += it }
        return ids
    }

    /**
     * Blocked: every channel bound as a system channel ([ChannelBindingEvent.system]) except the changelog
     * channel, and ticket channels (in ticket categories, ticket text channels including threads).
     */
    fun isImportBlockedChannel(channelId: Long, categoryIds: Set<Long> = ticketCategoryIds()): Boolean {
        if (channelId in systemChannelIds) return true
        if (ticketRepository.findByTextChannelId(channelId) != null) return true
        val channel = discordGateway.requireGuild().getGuildChannelById(channelId) ?: return false
        if (channel is ThreadChannel) return isImportBlockedChannel(channel.parentChannel.idLong, categoryIds)
        val parentId = (channel as? ICategorizableChannel)?.parentCategoryIdLong ?: return false
        return parentId != 0L && parentId in categoryIds
    }

    fun ticketPanelMessageId(): Long? =
        ticketSystemConfigRepository.findAll().firstOrNull()?.ticketMessageId?.takeIf { it != 0L }

    fun importCheck(webUser: WebUser, channelId: Long): Outcome.Fail? = when {
        isImportBlockedChannel(channelId) -> Outcome.Fail(403, UiMessage("embed.error.import-blocked"))
        !canAccessChannel(webUser, channelId) -> Outcome.Fail(403, UiMessage("embed.error.channel-forbidden"))
        else -> null
    }
}
