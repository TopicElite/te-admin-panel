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
 * Spam-Falle: Wer in den Fallen-Channel schreibt, bekommt 7 Tage Timeout, seine Nachrichten der
 * letzten 24 h werden gelöscht; der Timeout wird im Panel protokolliert und im Sanktionschat
 * gemeldet. Echte Nutzer schreiben dort nicht — Spam-Bots posten in jeden Channel.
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
        // Bewusst keine Ausnahme für die Team-Rolle (gekaperte Team-Accounts, `discord-sanktionen.md`).
        val member = event.member ?: return

        val content = event.message.contentRaw
        event.message.delete().queue(null) { logger.warn("Spam trap: message from ${member.id} not deleted: ${it.message}") }

        // Nach Bann/Kick eintreffende Nachrichten bringen einen Ersatz-Member mit, der nicht im Cache
        // steht — einen Nicht-mehr-Member kann Discord nicht timeouten.
        if (event.guild.getMemberById(member.idLong) == null) {
            logger.info("Spam trap: ${member.user.name} (${member.id}) is no longer a member - only the message was deleted")
            return
        }
        timeoutAndReport(member, event.channel.name, trapChannelId, event.messageIdLong, content)
    }

    /** Der Bot selbst, andere Bots und Webhooks bleiben außen vor. */
    private fun isTrappable(event: MessageReceivedEvent): Boolean =
        event.author.idLong != event.jda.selfUser.idLong && !event.author.isBot && !event.isWebhookMessage

    /**
     * Erst nach erfolgreichem Timeout aufräumen und melden — sonst stünde im Sanktionschat eine Strafe,
     * die nie griff. Admins und Rollen über dem Bot kann Discord nicht timeouten (nur `WARN`).
     */
    private fun timeoutAndReport(member: Member, channelName: String, trapChannelId: Long, trapMessageIdLong: Long, content: String) {
        member.timeoutFor(TIMEOUT)
            .reason(bot.get("bot.community.sanction.spam-trap-audit-reason", channelName))
            .queue(
                {
                    logger.info("Spam trap: ${member.user.name} (${member.id}) timed out for ${TIMEOUT.toDays()} days")
                    val until = OffsetDateTime.now().plus(TIMEOUT)
                    // `thenAcceptAsync`: Protokollieren legt ggf. den User an und ruft dabei Discord mit
                    // `complete()` auf — das ist in JDA-Callback-Threads verboten.
                    purgeRecentMessages(member, trapMessageIdLong).thenAcceptAsync { deleted ->
                        logger.info("Spam trap: $deleted more message(s) from ${member.id} deleted")
                        discordSanctionService.recordSpamTrapTimeout(member, trapChannelId, until, content, deleted)
                    }
                },
                { logger.warn("Spam trap: timeout for ${member.user.name} (${member.id}) failed: ${it.message}") },
            )
    }

    /**
     * Löscht die Nachrichten des Members aus [PURGE_WINDOW] in allen Channels, die der Bot lesen und
     * verwalten darf. Ein Timeout kann das anders als ein Bann nicht selbst — Discord bietet
     * „Nachrichten löschen" nur beim Bann an. Je Channel werden die letzten [PURGE_SCAN_LIMIT]
     * Nachrichten durchsucht; Spam landet in Sekunden, weiter zurück muss nicht gesucht werden.
     * Liefert die Zahl der gelöschten Nachrichten (ohne die aus dem Fallen-Channel).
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
