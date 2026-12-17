package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordSanctionService
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.events.message.MessageReceivedEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.OffsetDateTime
import java.util.concurrent.CompletableFuture

/**
 * Spam trap: whoever writes in the trap channel gets a 7-day timeout and their messages of the last
 * 24 h are deleted; the timeout is logged in the panel and reported in the sanction chat. Real users
 * do not write there; spam bots post in every channel.
 */
@BelongsToModule("discord-sanctions")
@Component
class SpamTrapListener(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val discordSanctionService: DiscordSanctionService,
    private val bot: BotTexts,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(SpamTrapListener::class.java)

    override fun onMessageReceived(event: MessageReceivedEvent) {
        if (!discordGateway.sendsToDiscord()) return
        val trapChannelId = discordBindingService.channel(ChannelBindingEvent.SPAM_TRAP) ?: return
        if (event.channel.idLong != trapChannelId || !isTrappable(event)) return
        // Deliberately no exception for the team role (hijacked team accounts).
        val member = event.member ?: return

        val content = event.message.contentRaw
        event.message.delete().queue(null) { logger.warn("Spam trap: message from ${member.id} not deleted: ${it.message}") }

        // Messages arriving after a ban/kick carry a stand-in member that is not cached; Discord cannot
        // time out someone who is no longer a member.
        if (event.guild.getMemberById(member.idLong) == null) {
            logger.info("Spam trap: ${member.user.name} (${member.id}) is no longer a member - only the message was deleted")
            return
        }
        timeoutAndReport(member, event.channel.name, trapChannelId, event.messageIdLong, content)
    }

    /** The bot itself, other bots and webhooks are ignored. */
    private fun isTrappable(event: MessageReceivedEvent): Boolean =
        event.author.idLong != event.jda.selfUser.idLong && !event.author.isBot && !event.isWebhookMessage

    /**
     * Clean up and report only after a successful timeout, otherwise the sanction chat would show a
     * penalty that never applied. Discord cannot time out admins and roles above the bot (only `WARN`).
     */
    private fun timeoutAndReport(member: Member, channelName: String, trapChannelId: Long, trapMessageIdLong: Long, content: String) {
        member.timeoutFor(TIMEOUT)
            .reason(bot.get("bot.community.sanction.spam-trap-audit-reason", channelName))
            .queue(
                {
                    logger.info("Spam trap: ${member.user.name} (${member.id}) timed out for ${TIMEOUT.toDays()} days")
                    val until = OffsetDateTime.now().plus(TIMEOUT)
                    // `thenAcceptAsync`: logging may create the user and call Discord with `complete()`, which is
                    // forbidden on JDA callback threads.
                    purgeRecentMessages(member, trapMessageIdLong).thenAcceptAsync { deleted ->
                        logger.info("Spam trap: $deleted more message(s) from ${member.id} deleted")
                        discordSanctionService.recordSpamTrapTimeout(member, trapChannelId, until, content, deleted)
                    }
                },
                { logger.warn("Spam trap: timeout for ${member.user.name} (${member.id}) failed: ${it.message}") },
            )
    }

    /**
     * Deletes the member's messages from [PURGE_WINDOW] in every channel the bot may read and manage.
     * Unlike a ban, a timeout cannot do this itself; Discord offers "delete messages" only with a ban.
     * Scans the last [PURGE_SCAN_LIMIT] messages per channel; spam lands within seconds, no need to
     * look further back. Returns the number of deleted messages (excluding the trap channel).
     */
    private fun purgeRecentMessages(member: Member, skipMessageIdLong: Long): CompletableFuture<Int> {
        val guild = member.guild
        val self = guild.selfMember
        val since = OffsetDateTime.now().minus(PURGE_WINDOW)
        val channels = (guild.channels.filterIsInstance<GuildMessageChannel>() + guild.threadChannels)
            .distinctBy { it.idLong }
            .filter { self.hasPermission(it, Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY, Permission.MESSAGE_MANAGE) }

        val perChannel = channels.map { channel ->
            channel.history.retrievePast(PURGE_SCAN_LIMIT).submit()
                .thenApply { messages ->
                    val own = messages.filter {
                        it.author.idLong == member.idLong && it.idLong != skipMessageIdLong && it.timeCreated.isAfter(since)
                    }
                    if (own.isNotEmpty()) channel.purgeMessages(own)
                    own.size
                }
                .exceptionally { error ->
                    logger.warn("Spam trap: channel ${channel.id} not cleaned up: ${error.message}")
                    0
                }
        }
        return CompletableFuture.allOf(*perChannel.toTypedArray()).thenApply { perChannel.sumOf { it.join() } }
    }

    companion object {
        val TIMEOUT: Duration = Duration.ofDays(7)
        val PURGE_WINDOW: Duration = Duration.ofHours(24)
        const val PURGE_SCAN_LIMIT = 100
    }
}
