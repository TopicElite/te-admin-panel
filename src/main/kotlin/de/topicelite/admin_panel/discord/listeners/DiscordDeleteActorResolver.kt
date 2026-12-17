package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.utils.logger
import jakarta.annotation.PreDestroy
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.audit.AuditLogEntry
import net.dv8tion.jda.api.entities.Guild
import org.springframework.stereotype.Component
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Best-effort lookup of **who** deleted a message.
 *
 * Discord merges `MESSAGE_DELETE` entries (same deleter, author, channel → only `count` rises, no
 * new gateway event) and writes none for self-deletion. Therefore:
 * - New entries from the gateway ([onAuditEntry]) are matched to open requests directly.
 * - Otherwise a batched fetch ([FETCH_DELAY_MS] after the delete, at most one per
 *   [FETCH_INTERVAL_MS]) reads the latest entries; new entries or risen `count` values with
 *   matching author + channel name the deleter. No match → `null` ("author or unknown").
 * - Bulk deletes: gateway entry of the channel within [BULK_GATEWAY_WINDOW_MS], otherwise a fetch
 *   ([BULK_FETCH_WINDOW_SECONDS] window).
 *
 * Needs "View Audit Log". Only `queue()`.
 */
@BelongsToModule("discord-logs")
@Component
class DiscordDeleteActorResolver(
    private val discordGateway: DiscordGateway,
) : JdaReadyCallback {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private class PendingDelete(val authorId: Long, val channelId: Long, val callback: (Long?) -> Unit)
    private class Delta(val entry: AuditLogEntry, var remaining: Int)

    private val lock = Any()
    private val pending = mutableListOf<PendingDelete>() // guarded by `lock`
    private val lastSeenCount = ConcurrentHashMap<Long, Int>()
    private val recentBulk = ConcurrentHashMap<Long, Pair<Long, Long>>() // channel → (actor, timestamp)

    @Volatile
    private var seeded = false

    @Volatile
    private var lastFetchAt = 0L
    private val fetchScheduled = AtomicBoolean(false)

    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "discord-log-delete-actor").apply { isDaemon = true }
    }

    override fun onJdaReady() {
        if (!discordGateway.sendsToDiscord()) return
        seed()
    }

    @PreDestroy
    fun shutdown() {
        scheduler.shutdownNow()
    }

    /** Records the current state so old entries do not count as "new" after start. */
    private fun seed() {
        if (!canReadAudit()) return
        try {
            guild.retrieveAuditLogs().type(ActionType.MESSAGE_DELETE).limit(SEED_LIMIT).queue(
                { entries ->
                    entries.forEach { lastSeenCount[it.idLong] = count(it) }
                    seeded = true
                },
                { e -> logger.warn("Audit log (message deletions) not readable: {}", e.message) },
            )
        } catch (e: Exception) {
            logger.warn("Audit log (message deletions) not readable: {}", e.message)
        }
    }

    /** From the audit listener: new `MESSAGE_DELETE`/`MESSAGE_BULK_DELETE` entries. */
    fun onAuditEntry(entry: AuditLogEntry) {
        when (entry.type) {
            ActionType.MESSAGE_BULK_DELETE ->
                recentBulk[entry.targetIdLong] = entry.userIdLong to System.currentTimeMillis()
            ActionType.MESSAGE_DELETE -> matchGatewayEntry(entry)
            else -> Unit
        }
    }

    private fun matchGatewayEntry(entry: AuditLogEntry) {
        val channelId = channelOf(entry)
        val matched = synchronized(lock) {
            pending.firstOrNull { it.authorId == entry.targetIdLong && it.channelId == channelId }
                ?.also {
                    pending.remove(it)
                    lastSeenCount[entry.idLong] = count(entry)
                }
        }
        matched?.let { safe(it.callback, entry.userIdLong) }
    }

    /** Deleter of a single message; [callback] fires exactly once, `null` = unknown. */
    fun request(authorId: Long, channelId: Long, callback: (Long?) -> Unit) {
        if (!discordGateway.sendsToDiscord() || !canReadAudit()) return safe(callback, null)
        if (!seeded) {
            seed()
            return safe(callback, null)
        }
        val accepted = synchronized(lock) {
            if (pending.size >= MAX_PENDING) false else pending.add(PendingDelete(authorId, channelId, callback))
        }
        if (!accepted) return safe(callback, null)
        scheduleFetch()
    }

    /** Actor of a bulk delete in [channelId]; `null` = unknown. */
    fun resolveBulk(channelId: Long, callback: (Long?) -> Unit) {
        if (!discordGateway.sendsToDiscord()) return safe(callback, null)
        scheduler.schedule(Runnable { resolveBulkNow(channelId, callback) }, FETCH_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    private fun resolveBulkNow(channelId: Long, callback: (Long?) -> Unit) {
        val recent = recentBulk[channelId]?.takeIf { System.currentTimeMillis() - it.second < BULK_GATEWAY_WINDOW_MS }
        if (recent != null) return safe(callback, recent.first)
        if (!canReadAudit()) return safe(callback, null)
        try {
            guild.retrieveAuditLogs().type(ActionType.MESSAGE_BULK_DELETE).limit(BULK_FETCH_LIMIT).queue(
                { entries ->
                    val since = OffsetDateTime.now().minusSeconds(BULK_FETCH_WINDOW_SECONDS)
                    val hit = entries.firstOrNull { it.targetIdLong == channelId && it.timeCreated.isAfter(since) }
                    safe(callback, hit?.userIdLong)
                },
                { safe(callback, null) },
            )
        } catch (e: Exception) {
            safe(callback, null)
        }
    }

    private fun scheduleFetch() {
        if (!fetchScheduled.compareAndSet(false, true)) return
        val delay = maxOf(FETCH_DELAY_MS, lastFetchAt + FETCH_INTERVAL_MS - System.currentTimeMillis())
        scheduler.schedule(Runnable { fetch() }, delay, TimeUnit.MILLISECONDS)
    }

    private fun fetch() {
        fetchScheduled.set(false)
        lastFetchAt = System.currentTimeMillis()
        val batch = synchronized(lock) { pending.toList().also { pending.clear() } }
        if (batch.isEmpty()) return
        try {
            guild.retrieveAuditLogs().type(ActionType.MESSAGE_DELETE).limit(FETCH_LIMIT).queue(
                { entries -> match(entries, batch) },
                { batch.forEach { safe(it.callback, null) } },
            )
        } catch (e: Exception) {
            batch.forEach { safe(it.callback, null) }
        }
    }

    private fun match(entries: List<AuditLogEntry>, batch: List<PendingDelete>) {
        val deltas = countIncreases(entries)
        trimLastSeen()
        for (request in batch) {
            val hit = deltas.firstOrNull {
                it.remaining > 0 && it.entry.targetIdLong == request.authorId && channelOf(it.entry) == request.channelId
            }
            if (hit != null) {
                hit.remaining--
                safe(request.callback, hit.entry.userIdLong)
            } else {
                safe(request.callback, null)
            }
        }
    }

    /** New entries and risen `count` values since the last look. */
    private fun countIncreases(entries: List<AuditLogEntry>): List<Delta> = synchronized(lock) {
        entries.map { entry ->
            val now = count(entry)
            val before = lastSeenCount.put(entry.idLong, now) ?: 0
            Delta(entry, now - before)
        }.filter { it.remaining > 0 }
    }

    /** Forgets the oldest entries (smallest IDs) when the list grows too long. */
    private fun trimLastSeen() {
        if (lastSeenCount.size > LAST_SEEN_MAX) {
            lastSeenCount.keys.sorted().take(lastSeenCount.size - LAST_SEEN_KEEP).forEach { lastSeenCount.remove(it) }
        }
    }

    private fun count(entry: AuditLogEntry): Int = entry.options["count"]?.toString()?.toIntOrNull() ?: 1

    private fun channelOf(entry: AuditLogEntry): Long? = entry.options["channel_id"]?.toString()?.toLongOrNull()

    private fun canReadAudit(): Boolean = guild.selfMember.hasPermission(Permission.VIEW_AUDIT_LOGS)

    private fun safe(callback: (Long?) -> Unit, actorId: Long?) {
        try {
            callback(actorId)
        } catch (e: Exception) {
            logger.warn("Deleter callback failed: {}", e.message)
        }
    }

    private companion object {
        const val FETCH_DELAY_MS = 1500L
        const val FETCH_INTERVAL_MS = 2000L
        const val FETCH_LIMIT = 10
        const val SEED_LIMIT = 25
        const val MAX_PENDING = 200
        const val BULK_GATEWAY_WINDOW_MS = 15_000L
        const val BULK_FETCH_LIMIT = 5
        const val BULK_FETCH_WINDOW_SECONDS = 30L
        const val LAST_SEEN_MAX = 1000
        const val LAST_SEEN_KEEP = 500
    }
}
