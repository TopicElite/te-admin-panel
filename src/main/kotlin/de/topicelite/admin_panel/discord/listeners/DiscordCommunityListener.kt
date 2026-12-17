package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordCommunityPublisher
import de.topicelite.admin_panel.discord.services.DiscordWelcomeService
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdatePendingEvent
import net.dv8tion.jda.api.events.message.MessageBulkDeleteEvent
import net.dv8tion.jda.api.events.message.MessageDeleteEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.springframework.stereotype.Component

/**
 * Discord community: rules confirmation (for welcome/auto roles "after confirmation") and deleted
 * panel messages. Checks the stored panel messages on start. Join/leave go through
 * `MembershipListener`, behind the account age check.
 */
@BelongsToModule("discord-community")
@Component
class DiscordCommunityListener(
    private val discordGateway: DiscordGateway,
    private val welcomeService: DiscordWelcomeService,
    private val publisher: DiscordCommunityPublisher,
) : ListenerAdapter(), JdaReadyCallback {

    private val logger = logger()

    override fun onGuildMemberUpdatePending(event: GuildMemberUpdatePendingEvent) {
        if (event.newPending) return
        if (!discordGateway.sendsToDiscord()) return
        try {
            welcomeService.onMemberScreeningPassed(event.member)
        } catch (e: Exception) {
            logger.error("Rules acceptance of {} not processed: {}", event.member.idLong, e.message, e)
        }
    }

    override fun onMessageDelete(event: MessageDeleteEvent) {
        // Cheap filter first: the set lives in memory, no DB access for unrelated messages.
        val messageId = event.messageIdLong
        if (!publisher.isPanelMessage(messageId)) return
        if (!discordGateway.sendsToDiscord()) return
        publisher.markMessageDeleted(messageId)
    }

    override fun onMessageBulkDelete(event: MessageBulkDeleteEvent) {
        val panelIds = event.messageIds.mapNotNull { it.toLongOrNull() }.filter { publisher.isPanelMessage(it) }
        if (panelIds.isEmpty()) return
        if (!discordGateway.sendsToDiscord()) return
        panelIds.forEach { publisher.markMessageDeleted(it) }
    }

    override fun onJdaReady() {
        if (!discordGateway.sendsToDiscord()) return
        try {
            publisher.verifyPostedMessages()
        } catch (e: Exception) {
            logger.error("Startup check of the Panel messages failed: {}", e.message, e)
        }
    }
}
