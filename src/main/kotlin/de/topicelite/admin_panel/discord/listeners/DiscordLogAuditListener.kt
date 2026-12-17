package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.services.DiscordLogConfigService
import de.topicelite.admin_panel.discord.services.DiscordLogEntry
import de.topicelite.admin_panel.discord.services.DiscordLogService
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import jakarta.annotation.PreDestroy
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.audit.AuditLogEntry
import net.dv8tion.jda.api.events.guild.GuildAuditLogEntryCreateEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Discord logs from the **audit log**, wherever an actor is needed: ban/kick/timeout/prune, member
 * roles, channels/threads/permissions, roles, guild, emojis, stickers, webhooks, integrations,
 * events, AutoMod rules. Rendering: [AuditLogEntryFormatter].
 *
 * Runs **alongside** `DiscordModerationListener`, which feeds `DISCORD_SANCTION` and the panel
 * records. `DiscordLogService.log` filters the bot's own actions per event via `includeOwnBot`.
 * `MESSAGE_DELETE`/`MESSAGE_BULK_DELETE` are not posted, they only feed
 * [DiscordDeleteActorResolver].
 *
 * The event thread only formats (cache access): no REST, no DB.
 */
@BelongsToModule("discord-logs")
@Component
class DiscordLogAuditListener(
    private val discordGateway: DiscordGateway,
    private val configService: DiscordLogConfigService,
    private val logService: DiscordLogService,
    private val resolver: DiscordDeleteActorResolver,
    private val bot: BotTexts,
) : ListenerAdapter() {

    private val logger = logger()

    /** Pure position changes per actor, collected into one "channel order changed" entry. */
    private val positionBatches = ConcurrentHashMap<Long, MutableSet<Long>>()
    private val coalescer = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "discord-log-audit").apply { isDaemon = true }
    }

    @PreDestroy
    fun shutdown() {
        coalescer.shutdownNow()
    }

    override fun onGuildAuditLogEntryCreate(event: GuildAuditLogEntryCreateEvent) {
        val entry = event.entry
        if (entry.type == ActionType.MESSAGE_DELETE || entry.type == ActionType.MESSAGE_BULK_DELETE) {
            if (discordGateway.sendsToDiscord()) resolver.onAuditEntry(entry)
            return
        }
        if (!discordGateway.sendsToDiscord()) return
        try {
            val type = AuditLogEntryFormatter.eventTypeFor(entry) ?: return
            if (configService.snapshot().target(type) == null) return
            handle(entry, type)
        } catch (e: Exception) {
            logger.warn("Audit log entry {} ({}) not logged: {}", entry.idLong, entry.type, e.message)
        }
    }

    private fun handle(entry: AuditLogEntry, type: DiscordLogEventType) {
        val actor = entry.userIdLong.takeIf { it != 0L }
        if (AuditLogEntryFormatter.isPositionOnly(entry)) return coalescePosition(actor ?: 0L, entry.targetIdLong)

        val details = AuditLogEntryFormatter.describe(bot, entry, type)
        logService.log(
            DiscordLogEntry(
                type = type,
                title = AuditLogTitles.title(bot, entry.type, type),
                lines = details.lines,
                targetUserId = details.targetUserId,
                actorId = actor,
                channelId = details.channelId,
                thumbnailUrl = details.thumbnailUrl,
                panelPath = details.panelPath,
            ),
        )
    }

    private fun coalescePosition(actorId: Long, channelId: Long) {
        var created = false
        val set = positionBatches.computeIfAbsent(actorId) {
            created = true
            ConcurrentHashMap.newKeySet()
        }
        set.add(channelId)
        if (created) coalescer.schedule(Runnable { flushPositions(actorId) }, POSITION_BATCH_SECONDS, TimeUnit.SECONDS)
    }

    private fun flushPositions(actorId: Long) {
        try {
            val set = positionBatches.remove(actorId) ?: return
            if (set.isEmpty()) return
            logService.log(
                DiscordLogEntry(
                    type = DiscordLogEventType.CHANNEL_UPDATE,
                    title = bot.get("bot.logs.title.channel-order", set.size),
                    lines = listOf("**" + bot.get("bot.logs.field.channels") + ":** " + set.sorted().joinToString(", ") { "<#$it>" }),
                    actorId = actorId.takeIf { it != 0L },
                ),
            )
        } catch (e: Exception) {
            logger.warn("Channel order not logged: {}", e.message)
        }
    }

    private companion object {
        const val POSITION_BATCH_SECONDS = 5L
    }
}
