package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.DiscordCachedMessage
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.repositories.DiscordCachedMessageRepository
import de.topicelite.admin_panel.utils.logger
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Nachrichten-Zwischenspeicher für Bearbeiten-/Löschen-Logs (`docs/handbook/discord.md#discord-logs`).
 * [onMessage] legt auf dem JDA-Event-Thread nur in einen Puffer — **kein DB-Zugriff**; Schreiben,
 * [lookup]/[lookupAll] und [onEdit] laufen auf dem Thread `discord-log-cache` in Reihenfolge (FIFO),
 * ein Lookup vor einem Edit sieht also garantiert noch den alten Inhalt.
 */
@Service
class DiscordMessageCacheService(
    private val repository: DiscordCachedMessageRepository,
    private val configService: DiscordLogConfigService,
    private val logService: DiscordLogService,
    private val discordGateway: DiscordGateway,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    /** Noch nicht geschriebene Nachrichten, nach Message-ID. */
    private val pending = ConcurrentHashMap<Long, DiscordCachedMessage>()

    private val executor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "discord-log-cache").apply { isDaemon = true }
    }

    @Volatile
    private var lastOverflowWarn = 0L

    companion object {
        const val MAX_CONTENT = 4000
        /** Spaltenlänge `author_name`. */
        private const val MAX_AUTHOR_NAME = 100
        private const val MAX_PENDING = 5000
        private const val FLUSH_SECONDS = 2L
        private val MESSAGE_LOG_TYPES = listOf(
            DiscordLogEventType.MESSAGE_EDIT,
            DiscordLogEventType.MESSAGE_DELETE,
            DiscordLogEventType.MESSAGE_BULK_DELETE,
        )
    }

    @PostConstruct
    fun start() {
        executor.scheduleWithFixedDelay(::flushSafely, FLUSH_SECONDS, FLUSH_SECONDS, TimeUnit.SECONDS)
    }

    @PreDestroy
    fun shutdown() {
        // Letzten Puffer noch wegschreiben, dann Thread beenden.
        try {
            executor.submit(Runnable { flushSafely() }).get(5, TimeUnit.SECONDS)
        } catch (e: Exception) {
            logger.warn("Discord message cache: last buffer not written: {}", e.message)
        }
        executor.shutdownNow()
    }

    /** Nimmt eine neue Nachricht in den Puffer, sofern sie gecacht werden darf ([cacheable]). */
    fun onMessage(message: Message) {
        if (!discordGateway.sendsToDiscord()) return
        try {
            val snap = configService.snapshot()
            if (!cacheable(message, snap)) return
            val attachments = message.attachments.joinToString("\n") { "${it.fileName}|${it.url}" }
            if (message.contentRaw.isEmpty() && attachments.isEmpty()) return
            if (pending.size >= MAX_PENDING) {
                warnOverflow()
                return
            }
            pending[message.idLong] = DiscordCachedMessage(
                messageId = message.idLong,
                channelId = message.channelIdLong,
                authorId = message.author.idLong,
                authorName = DiscordLogFormatter.truncate(message.author.name, MAX_AUTHOR_NAME),
                content = DiscordLogFormatter.truncate(message.contentRaw, MAX_CONTENT),
                attachments = attachments,
                createdAt = SystemTime.utcOf(message.timeCreated)!!,
            )
        } catch (e: Exception) {
            logger.warn("Message {} not cached: {}", message.idLong, e.message)
        }
    }

    /**
     * Logs und Cache an, mindestens ein Nachrichten-Log aktiv, unser Server, kein Webhook, kein
     * System- oder (bei `ignoreBots`) Bot-Autor, kein Log-/ausgenommener Kanal, keine ausgenommene Rolle.
     */
    private fun cacheable(message: Message, snap: DiscordLogSnapshot): Boolean {
        if (!snap.enabled || !snap.messageCacheEnabled) return false
        if (MESSAGE_LOG_TYPES.none { snap.target(it) != null }) return false
        if (!message.isFromGuild || message.guildIdLong != guild.idLong) return false
        if (message.isWebhookMessage) return false
        val author = message.author
        if (author.isSystem || (author.isBot && snap.ignoreBots)) return false
        if (logService.isIgnoredChannel(message.channelIdLong, snap)) return false
        return !(snap.ignoredRoleIds.isNotEmpty() && message.member?.roles?.any { it.idLong in snap.ignoredRoleIds } == true)
    }

    /** Losgelöste Kopie der gecachten Nachricht oder `null`. Fehler ergeben `null`. */
    fun lookup(messageId: Long): CompletableFuture<DiscordCachedMessage?> =
        CompletableFuture.supplyAsync({
            try {
                (pending[messageId] ?: repository.findById(messageId).orElse(null))?.copy()
            } catch (e: Exception) {
                logger.warn("Cache lookup {} failed: {}", messageId, e.message)
                null
            }
        }, executor)

    /** Alle gefundenen Nachrichten zu [ids] (fehlende fallen weg). */
    fun lookupAll(ids: List<Long>): CompletableFuture<List<DiscordCachedMessage>> =
        CompletableFuture.supplyAsync({
            try {
                val fromBuffer = ids.mapNotNull { pending[it]?.copy() }
                val found = fromBuffer.map { it.messageId }.toSet()
                val rest = ids.filter { it !in found }
                fromBuffer + if (rest.isEmpty()) emptyList() else repository.findAllById(rest).map { it.copy() }
            } catch (e: Exception) {
                logger.warn("Cache lookup for {} messages failed: {}", ids.size, e.message)
                emptyList()
            }
        }, executor)

    /** Übernimmt den neuen Inhalt einer bearbeiteten Nachricht — nur, wenn sie schon im Cache ist. */
    fun onEdit(messageId: Long, newContent: String) {
        if (!discordGateway.sendsToDiscord()) return
        executor.execute {
            try {
                val content = DiscordLogFormatter.truncate(newContent, MAX_CONTENT)
                val now = utcNow()
                val buffered = pending[messageId]
                if (buffered != null) {
                    buffered.content = content
                    buffered.editedAt = now
                } else {
                    repository.findById(messageId).ifPresent {
                        it.content = content
                        it.editedAt = now
                        repository.save(it)
                    }
                }
            } catch (e: Exception) {
                logger.warn("Cache edit {} failed: {}", messageId, e.message)
            }
        }
    }

    /** Aufbewahrungsfrist — 03:20 Systemzeit, abseits der belegten 04:00–04:45-Slots. */
    @BelongsToModule("discord-logs", runsWhenOff = true)
    @Scheduled(cron = "0 20 3 * * *")
    fun cleanup() {
        try {
            val snap = configService.snapshot()
            if (!snap.messageCacheEnabled) {
                pending.clear()
                repository.deleteAllInBatch()
                logger.info("Discord message cache disabled - all entries deleted")
                return
            }
            val days = snap.messageCacheRetentionDays.coerceIn(1, 30).toLong()
            val deleted = repository.deleteByCreatedAtBefore(utcNow().minusDays(days))
            logger.info("Discord message cache: {} entries older than {} days deleted", deleted, days)
        } catch (e: Exception) {
            logger.warn("Discord message cache cleanup failed: {}", e.message)
        }
    }

    private fun flushSafely() {
        try {
            flush()
        } catch (t: Throwable) {
            // Nie bis in den Executor durchreichen — eine Ausnahme beendet sonst den Zeitplan.
            logger.warn("Discord message cache write failed: {}", t.message)
        }
    }

    private fun flush() {
        if (pending.isEmpty()) return
        val batch = pending.keys.toList().mapNotNull { pending.remove(it) }
        if (batch.isEmpty()) return
        try {
            repository.saveAll(batch)
        } catch (e: Exception) {
            // Bewusst nicht erneut einreihen: Ein dauerhafter DB-Fehler soll den Puffer nicht volllaufen lassen.
            logger.warn("Discord message cache: {} messages not saved: {}", batch.size, e.message)
        }
    }

    private fun warnOverflow() {
        val now = System.currentTimeMillis()
        if (now - lastOverflowWarn < 10 * 60 * 1000L) return
        lastOverflowWarn = now
        logger.warn("Discord message cache: buffer full ({}), new messages are not cached", MAX_PENDING)
    }
}
