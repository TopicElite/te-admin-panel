package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.time.DiscordTimestamps
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.events.channel.update.ChannelUpdatePositionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.springframework.stereotype.Component
import java.awt.Color
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@BelongsToModule("discord-logs")
@Component
class ChannelOrderListener(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val bot: BotTexts,
) : ListenerAdapter() {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val affectedChannels: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val pendingFlush = AtomicReference<ScheduledFuture<*>?>(null)

    override fun onChannelUpdatePosition(event: ChannelUpdatePositionEvent) {
        if (!discordGateway.sendsToDiscord()) return
        if (discordBindingService.channel(ChannelBindingEvent.CHANNEL_ORDER_AUDIT) == null) return
        // Kanäle, die der Bot nicht sehen darf, kennt JDA seit 6.7 nur verschleiert (Discords
        // Kanal-Verschleierung): Position stimmt, der Name nicht — in der DM stünde Unsinn.
        if (event.channel.isObfuscated) return

        affectedChannels.add("#${event.channel.name}")

        // Cancel existing scheduled flush and reschedule — last event resets the window
        pendingFlush.getAndSet(
            scheduler.schedule(::flush, 2, TimeUnit.SECONDS)
        )?.cancel(false)
    }

    private fun flush() {
        val channels = affectedChannels.toSortedSet()
        affectedChannels.clear()
        if (channels.isEmpty()) return

        guild.retrieveAuditLogs()
            .type(ActionType.CHANNEL_UPDATE)
            .limit(5)
            .queue({ entries ->
                val entry = entries.firstOrNull()
                val actor = entry?.user
                val actorText = if (actor != null)
                    "<@${actor.idLong}> (`${actor.name}` · `${actor.idLong}`)"
                else
                    bot.get("bot.logs.channel-order.unknown-actor")

                val components = buildComponents(actorText, channels)

                discordBindingService.textChannel(ChannelBindingEvent.CHANNEL_ORDER_AUDIT)
                    ?.sendMessage("")
                    ?.useComponentsV2()
                    ?.setComponents(Container.of(components).withAccentColor(Color(0xf39c12)))
                    ?.queue(null) { logger.warn("Sending channel order log failed: ${it.message}") }
            }, { e ->
                logger.warn("Audit log fetch for channel order failed: ${e.message}")
            })
    }

    private fun buildComponents(actorText: String, channels: Set<String>): List<ContainerChildComponent> {
        val channelList = channels.joinToString("\n").take(1024)
        return listOf(
            TextDisplay.of(
                "## " + bot.get("bot.logs.channel-order.title") + "\n" +
                "**" + bot.get("bot.logs.field.from") + ":** $actorText\n" +
                bot.get("bot.logs.channel-order.affected", channels.size) + "\n$channelList\n" +
                "-# ${DiscordTimestamps.full(Instant.now())}"
            )
        )
    }
}
