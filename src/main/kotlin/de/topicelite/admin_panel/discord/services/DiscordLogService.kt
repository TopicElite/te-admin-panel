package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.utils.logger
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import net.dv8tion.jda.api.components.MessageTopLevelComponent
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.entities.channel.attribute.ICategorizableChannel
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException
import net.dv8tion.jda.api.exceptions.RateLimitedException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.utils.MarkdownSanitizer
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder
import net.dv8tion.jda.api.Permission
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Ein Eintrag für die Discord-Logs. Wird vom [DiscordLogService] in den Kanal des Ereignistyps
 * gepostet — gebündelt, gedrosselt und ohne Pings.
 *
 * @property actorId wer gehandelt hat (Audit-Log), `null` = unbekannt
 * @property targetUserId betroffenes Mitglied, erscheint als „ID …" in der Fußzeile
 * @property channelId Kanal des Geschehens — für `MESSAGE_*` Grundlage der Kanal-Ausnahmen
 * @property panelPath z. B. `/user/{id}/view`; ergibt „Im Panel öffnen", wenn `panel.base-url` gesetzt ist
 */
data class DiscordLogEntry(
    val type: DiscordLogEventType,
    val title: String,
    val lines: List<String>,
    val targetUserId: Long? = null,
    val actorId: Long? = null,
    val channelId: Long? = null,
    val thumbnailUrl: String? = null,
    val panelPath: String? = null,
)

/**
 * Versand der Discord-Logs (Bot-Nachrichten, nie Webhooks): [log] reiht nur ein (kein DB-Zugriff,
 * kein REST), der Thread `discord-log-sender` leert die Warteschlangen je Kanal gedrosselt.
 */
@Service
class DiscordLogService(
    private val mainConfig: MainConfig,
    private val configService: DiscordLogConfigService,
    private val roleCheckService: DiscordRoleCheckService,
    private val inviteTracker: DiscordInviteTracker,
    private val discordGateway: DiscordGateway,
    private val bot: BotTexts,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private class QueuedEntry(val entry: DiscordLogEntry, val epochSecond: Long)

    /** Warteschlange je Log-Kanal. `carry` gehört allein dem Versand-Thread. */
    private class ChannelQueue {
        val queue = ConcurrentLinkedQueue<QueuedEntry>()
        val size = AtomicInteger(0)
        val dropped = AtomicInteger(0)
        val inFlight = AtomicInteger(0)
        var carry: DiscordLogFormatter.RenderedEntry? = null
    }

    private val queues = ConcurrentHashMap<Long, ChannelQueue>()
    private val lastWarn = ConcurrentHashMap<Long, Long>()

    private val sender = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "discord-log-sender").apply { isDaemon = true }
    }

    companion object {
        const val QUEUE_CAP = 1000
        const val TICK_MS = 1500L
        const val MESSAGES_PER_TICK = 2
        /** Mehr gleichzeitig unterwegs stauten sich bei einer Flut in JDAs Ratelimit-Warteschlange. */
        const val MAX_IN_FLIGHT = 2
        const val ENTRIES_PER_MESSAGE = 5
        const val MAX_TEXT = 3800
        const val MAX_COMPONENTS = 38
        private const val WARN_INTERVAL_MS = 10 * 60 * 1000L
        private const val NEW_ACCOUNT_DAYS = 7L
    }

    @PostConstruct
    fun start() {
        sender.scheduleWithFixedDelay(::tick, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS)
        // Snapshot einmal vorwärmen — sonst baut ihn das erste Ereignis auf dem JDA-Event-Thread.
        if (discordGateway.sendsToDiscord()) sender.execute { runCatching { configService.snapshot() } }
    }

    @PreDestroy
    fun shutdown() {
        sender.shutdownNow()
    }

    /** Nicht blockierend, von jedem Thread aus aufrufbar. */
    fun log(entry: DiscordLogEntry) {
        if (!discordGateway.sendsToDiscord()) return
        try {
            val snap = configService.snapshot()
            val target = snap.target(entry.type) ?: return
            if (!target.includeOwnBot && entry.actorId != null && entry.actorId == guild.jda.selfUser.idLong) return
            val channelId = entry.channelId
            if (entry.type.name.startsWith("MESSAGE_") && channelId != null && isIgnoredChannel(channelId, snap)) return
            enqueue(target.channelId, QueuedEntry(entry, Instant.now().epochSecond))
        } catch (e: Exception) {
            logger.warn("Discord log {} not queued: {}", entry.type, e.message)
        }
    }

    /**
     * MEMBER_JOIN — aufgerufen vom `MembershipListener` nach Account-Alter-Prüfung.
     * Die genutzte Einladung kommt asynchron vom [DiscordInviteTracker] (höchstens 3 s).
     */
    fun memberJoined(member: Member, joinCount: Int?, accountAgeBlocked: Boolean) {
        if (!discordGateway.sendsToDiscord()) return
        if (configService.snapshot().target(DiscordLogEventType.MEMBER_JOIN) == null) return
        val user = member.user
        val created = user.timeCreated.toEpochSecond()
        val isNew = user.timeCreated.isAfter(OffsetDateTime.now().minusDays(NEW_ACCOUNT_DAYS))
        val memberCount = member.guild.memberCount
        val base = buildList {
            add(DiscordLogFormatter.userLine(user.idLong, user.name))
            if (user.isBot) add(bot.get("bot.logs.member.bot-account"))
            add("**" + bot.get("bot.logs.field.account-created") + ":** <t:$created:D> (<t:$created:R>)" + if (isNew) " · " + bot.get("bot.logs.member.new-account") else "")
            add("**" + bot.get("bot.logs.field.member-number") + ":** $memberCount")
            joinCount?.let { add("**" + bot.get("bot.logs.field.joins") + ":** $it") }
        }
        inviteTracker.resolveJoin { invite ->
            val lines = base.toMutableList()
            lines += "**" + bot.get("bot.logs.field.invite") + ":** " + (invite ?: bot.get("bot.logs.invite.unknown"))
            if (accountAgeBlocked) lines += bot.get("bot.logs.member.account-too-young")
            log(
                DiscordLogEntry(
                    type = DiscordLogEventType.MEMBER_JOIN,
                    title = DiscordLogEventType.MEMBER_JOIN.title(bot),
                    lines = lines,
                    targetUserId = user.idLong,
                    actorId = user.idLong,
                    thumbnailUrl = user.effectiveAvatarUrl,
                    panelPath = "/user/${user.idLong}/view",
                ),
            )
        }
    }

    /** MEMBER_LEAVE — `member` ist `null`, wenn er nicht im Cache war (kurz nach einem Neustart). */
    fun memberLeft(user: User, member: Member?) {
        if (!discordGateway.sendsToDiscord()) return
        if (configService.snapshot().target(DiscordLogEventType.MEMBER_LEAVE) == null) return
        val lines = buildList {
            add(DiscordLogFormatter.userLine(user.idLong, user.name))
            if (member != null) {
                val roles = member.roles
                add("**" + bot.get("bot.logs.field.roles") + ":** " + if (roles.isEmpty()) bot.get("bot.logs.value.none") else roles.joinToString(" ") { it.asMention })
                val joined = member.timeJoined
                add(
                    "**" + bot.get("bot.logs.field.member-since") + ":** <t:${joined.toEpochSecond()}:R> " +
                        "(${DiscordLogFormatter.duration(bot, joined, OffsetDateTime.now())})",
                )
            } else {
                add(bot.get("bot.logs.member.roles-unknown"))
            }
        }
        log(
            DiscordLogEntry(
                type = DiscordLogEventType.MEMBER_LEAVE,
                title = DiscordLogEventType.MEMBER_LEAVE.title(bot),
                lines = lines,
                targetUserId = user.idLong,
                actorId = user.idLong,
                thumbnailUrl = user.effectiveAvatarUrl,
                panelPath = "/user/${user.idLong}/view",
            ),
        )
    }

    /**
     * Test-Post aus dem Panel. **Nur HTTP-Threads** (`complete`). `channelId = 0` → Standard-Kanal.
     * @return `null` bei Erfolg, sonst die Fehlermeldung fürs Panel
     */
    fun sendTest(channelId: Long, editorName: String): UiMessage? {
        if (!discordGateway.sendsToDiscord()) return UiMessage("discord-admin.sending-disabled")
        val id = if (channelId != 0L) channelId else configService.snapshot().defaultChannelId
        if (id == 0L) return UiMessage("discord-admin.logs.error.no-channel")
        val issues = try {
            roleCheckService.checkChannel(id, ChannelPurpose.LOG)
        } catch (e: Exception) {
            emptyList()
        }
        if (issues.isNotEmpty()) return UiMessage("discord-admin.problems", issues)
        val channel = guild.getGuildChannelById(id) as? GuildMessageChannel
            ?: return UiMessage("discord-admin.logs.error.channel")
        return postTest(channel, editorName)
    }

    private fun postTest(channel: GuildMessageChannel, editorName: String): UiMessage? {
        val data = MessageCreateBuilder()
            .useComponentsV2()
            .setComponents(DiscordLogFormatter.renderTest(bot, MarkdownSanitizer.escape(editorName), Instant.now().epochSecond))
            .setAllowedMentions(emptyList())
            .build()
        return try {
            // complete(false): an JDAs Ratelimit-Speicher vorbei — kein minutenlanges Warten im HTTP-Thread.
            channel.sendMessage(data).complete(false)
            null
        } catch (e: RateLimitedException) {
            UiMessage("discord-admin.logs.error.rate-limit")
        } catch (e: InsufficientPermissionException) {
            UiMessage("discord-admin.logs.error.permission", e.permission.getName())
        } catch (e: ErrorResponseException) {
            when (e.errorResponse) {
                ErrorResponse.MISSING_PERMISSIONS, ErrorResponse.MISSING_ACCESS -> UiMessage("discord-admin.discord-error.missing-permissions")
                ErrorResponse.UNKNOWN_CHANNEL -> UiMessage("discord-admin.discord-error.unknown-channel")
                else -> UiMessage("discord-admin.discord-error.other", e.meaning)
            }
        } catch (e: Exception) {
            UiMessage("discord-admin.logs.error.send", e.message ?: "")
        }
    }

    /**
     * Liegt der Kanal (oder bei Threads der Elternkanal bzw. dessen Kategorie) in den Ausnahmen —
     * oder ist er selbst ein Log-Kanal? Gilt für Nachrichten-Logs und den Nachrichten-Cache.
     * Nur Cache-Zugriffe, kein REST.
     */
    fun isIgnoredChannel(channelId: Long, snap: DiscordLogSnapshot = configService.snapshot()): Boolean {
        if (channelId in snap.ignoredChannelIds || channelId in snap.logChannelIds) return true
        val channel: GuildChannel = guild.getGuildChannelById(channelId) ?: return false
        val base: GuildChannel = if (channel is ThreadChannel) channel.parentChannel else channel
        if (base.idLong in snap.ignoredChannelIds || base.idLong in snap.logChannelIds) return true
        val categoryId = (base as? ICategorizableChannel)?.parentCategoryIdLong ?: 0L
        return categoryId != 0L && categoryId in snap.ignoredCategoryIds
    }

    private fun enqueue(channelId: Long, item: QueuedEntry) {
        val cq = queues.computeIfAbsent(channelId) { ChannelQueue() }
        if (cq.size.incrementAndGet() > QUEUE_CAP) {
            cq.size.decrementAndGet()
            cq.dropped.incrementAndGet()
            return
        }
        cq.queue.add(item)
    }

    private fun tick() {
        try {
            if (!discordGateway.sendsToDiscord()) return
            val domain = mainConfig.domain
            for ((channelId, cq) in queues) {
                if (cq.carry == null && cq.queue.isEmpty() && cq.dropped.get() == 0) continue
                try {
                    sendForChannel(channelId, cq, domain)
                } catch (e: Exception) {
                    warnLimited(channelId, "Discord log for channel $channelId failed: ${e.message}")
                }
            }
        } catch (t: Throwable) {
            // Nie bis in den Executor durchreichen — eine Ausnahme beendet sonst den Zeitplan.
            logger.warn("Discord log sending: {}", t.message)
        }
    }

    private fun sendForChannel(channelId: Long, cq: ChannelQueue, domain: String) {
        val channel = guild.getGuildChannelById(channelId) as? GuildMessageChannel
        if (channel == null || !guild.selfMember.hasPermission(channel, Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND)) {
            val lost = drain(cq)
            warnLimited(
                channelId,
                "Discord log channel $channelId missing or bot may not write there - $lost entries dropped",
            )
            return
        }
        var sent = 0
        while (sent < MESSAGES_PER_TICK && cq.inFlight.get() < MAX_IN_FLIGHT) {
            val components = nextMessage(cq, domain) ?: break
            val data = MessageCreateBuilder()
                .useComponentsV2()
                .setComponents(components)
                .setAllowedMentions(emptyList())
                .build()
            cq.inFlight.incrementAndGet()
            channel.sendMessage(data).queue(
                { cq.inFlight.decrementAndGet() },
                { e ->
                    cq.inFlight.decrementAndGet()
                    warnLimited(channelId, "Discord log in channel $channelId not sent: ${e.message}")
                },
            )
            sent++
        }
    }

    /** Stellt die nächste Nachricht zusammen (bis 5 Einträge, ≤ 3800 Zeichen, ≤ 38 Komponenten). */
    private fun nextMessage(cq: ChannelQueue, domain: String): List<MessageTopLevelComponent>? {
        val parts = mutableListOf<MessageTopLevelComponent>()
        var text = 0
        var components = 0
        var entries = 0

        val dropped = cq.dropped.getAndSet(0)
        if (dropped > 0) {
            val notice = bot.get("bot.logs.flood-dropped", dropped)
            parts += TextDisplay.of(notice)
            text += notice.length
            components += 1
        }

        while (entries < ENTRIES_PER_MESSAGE) {
            val rendered = cq.carry ?: pollRendered(cq, domain) ?: break
            cq.carry = null
            if (entries > 0 && (text + rendered.textLength > MAX_TEXT || components + rendered.componentCount > MAX_COMPONENTS)) {
                cq.carry = rendered
                break
            }
            parts += rendered.container
            text += rendered.textLength
            components += rendered.componentCount
            entries++
        }
        return parts.takeIf { it.isNotEmpty() }
    }

    private fun pollRendered(cq: ChannelQueue, domain: String): DiscordLogFormatter.RenderedEntry? {
        while (true) {
            val item = cq.queue.poll() ?: return null
            cq.size.decrementAndGet()
            try {
                return DiscordLogFormatter.render(bot, item.entry, domain, item.epochSecond)
            } catch (e: Exception) {
                // Ein kaputter Eintrag (z. B. ungültige Bild-URL) darf die übrigen nicht blockieren.
                logger.warn("Discord log {} not renderable: {}", item.entry.type, e.message)
            }
        }
    }

    private fun drain(cq: ChannelQueue): Int {
        var count = cq.dropped.getAndSet(0)
        if (cq.carry != null) count++
        cq.carry = null
        while (cq.queue.poll() != null) {
            cq.size.decrementAndGet()
            count++
        }
        return count
    }

    /** Höchstens eine Warnung je Kanal alle 10 Minuten. */
    private fun warnLimited(channelId: Long, message: String) {
        val now = System.currentTimeMillis()
        val last = lastWarn[channelId]
        if (last != null && now - last < WARN_INTERVAL_MS) return
        lastWarn[channelId] = now
        logger.warn(message)
    }
}
