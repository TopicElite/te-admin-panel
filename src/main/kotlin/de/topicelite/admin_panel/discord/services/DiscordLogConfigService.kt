package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.entities.DiscordLogConfig
import de.topicelite.admin_panel.discord.entities.DiscordLogEventSetting
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.repositories.DiscordLogConfigRepository
import de.topicelite.admin_panel.discord.repositories.DiscordLogEventSettingRepository
import de.topicelite.admin_panel.utils.logger
import org.springframework.stereotype.Service
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** A row of the event table on `/admin/discord/logs` (missing DB row = enum defaults). */
data class DiscordLogEventRow(
    val type: DiscordLogEventType,
    val enabled: Boolean,
    /** 0 = default channel. */
    val channelId: Long,
    val includeOwnBot: Boolean,
)

/** Where an event goes: actual channel (default already resolved) + bot filter. */
data class DiscordLogTarget(val channelId: Long, val includeOwnBot: Boolean)

/**
 * Immutable state of the log configuration at runtime (listeners, dispatcher, cache).
 * [targets] holds only enabled events with a resolvable channel.
 */
data class DiscordLogSnapshot(
    val enabled: Boolean,
    val defaultChannelId: Long,
    val ignoreBots: Boolean,
    val ignoredChannelIds: Set<Long>,
    val ignoredCategoryIds: Set<Long>,
    val ignoredRoleIds: Set<Long>,
    val messageCacheEnabled: Boolean,
    val messageCacheRetentionDays: Int,
    val resolveDeleteActor: Boolean,
    val targets: Map<DiscordLogEventType, DiscordLogTarget>,
) {
    /** `null` if logs are off, the event is off or no channel (not even a default) is set. */
    fun target(type: DiscordLogEventType): DiscordLogTarget? {
        if (!enabled) return null
        val target = targets[type] ?: return null
        return if (target.channelId != 0L) target else null
    }

    /** All channels logged into; their messages are never cached or logged (no loop). */
    val logChannelIds: Set<Long> = buildSet {
        if (defaultChannelId != 0L) add(defaultChannelId)
        targets.values.forEach { if (it.channelId != 0L) add(it.channelId) }
    }

    companion object {
        /** Fallback on DB errors: logs nothing, caches nothing. */
        val DISABLED = DiscordLogSnapshot(
            enabled = false,
            defaultChannelId = 0L,
            ignoreBots = true,
            ignoredChannelIds = emptySet(),
            ignoredCategoryIds = emptySet(),
            ignoredRoleIds = emptySet(),
            messageCacheEnabled = false,
            messageCacheRetentionDays = DiscordLogConfigService.DEFAULT_RETENTION_DAYS,
            resolveDeleteActor = false,
            targets = emptyMap(),
        )
    }
}

/**
 * Configuration of the Discord logs. The runtime reads **only** [snapshot], so no gateway event
 * hits the DB. [save] and [saveEventRows] are deliberately **not** `@Transactional`: the snapshot is
 * dropped only after the commit, otherwise a concurrent rebuild would pin the old state.
 */
@Service
class DiscordLogConfigService(
    private val repository: DiscordLogConfigRepository,
    private val eventSettingRepository: DiscordLogEventSettingRepository,
) {

    private val logger = logger()

    /** Snapshot + the generation it was built under; [expiresAt] set only for the error fallback. */
    private class CachedSnapshot(val generation: Long, val snapshot: DiscordLogSnapshot, val expiresAt: Long = Long.MAX_VALUE)

    private val cache = AtomicReference<CachedSnapshot?>(null)
    private val generation = AtomicLong(0)

    /** findOrCreate: creates the row with defaults (logs off) on first call. */
    fun get(): DiscordLogConfig = repository.findFirst() ?: repository.save(DiscordLogConfig())

    fun save(config: DiscordLogConfig, editorName: String): DiscordLogConfig {
        config.id = config.id?.takeIf { repository.existsById(it) } ?: repository.findFirst()?.id
        config.messageCacheRetentionDays = config.messageCacheRetentionDays.coerceIn(MIN_RETENTION_DAYS, MAX_RETENTION_DAYS)
        config.ignoredChannelIds.remove(0L)
        config.ignoredCategoryIds.remove(0L)
        config.ignoredRoleIds.remove(0L)
        config.updatedAt = utcNow()
        config.updatedBy = editorName.take(100)
        val saved = repository.save(config)
        invalidate()
        snapshot() // rebuild right here on the HTTP thread, not on the next event
        return saved
    }

    /** All events in enum order; missing rows get defaults, unknown DB keys are ignored. */
    fun eventRows(): List<DiscordLogEventRow> {
        val stored = eventSettingRepository.findAll().associateBy { it.eventKey }
        return DiscordLogEventType.entries.map { type -> rowFor(type, stored[type.name]) }
    }

    /** Upsert per `eventKey = type.name`. */
    fun saveEventRows(rows: List<DiscordLogEventRow>) {
        val stored = eventSettingRepository.findAll().associateBy { it.eventKey }
        val toSave = rows.map { row ->
            (stored[row.type.name] ?: DiscordLogEventSetting(eventKey = row.type.name)).apply {
                enabled = row.enabled
                channelId = row.channelId.coerceAtLeast(0L)
                includeOwnBot = row.includeOwnBot
            }
        }
        eventSettingRepository.saveAll(toSave)
        invalidate()
        snapshot()
    }

    /**
     * Current state for the runtime. Thread-safe, rebuilds on demand and never throws; on a DB
     * error it returns [DiscordLogSnapshot.DISABLED] (retried after one minute).
     */
    fun snapshot(): DiscordLogSnapshot {
        val gen = generation.get()
        val cached = cache.get()
        if (cached != null && cached.generation == gen && System.currentTimeMillis() < cached.expiresAt) {
            return cached.snapshot
        }
        return try {
            val built = build()
            // Capture the generation BEFORE reading: if a save happened meanwhile it no longer matches
            // and the next call rebuilds, so a stale state never sticks.
            cache.set(CachedSnapshot(gen, built))
            built
        } catch (e: Exception) {
            logger.warn("Discord logs: configuration not readable, logs off for now: {}", e.message)
            cache.set(CachedSnapshot(gen, DiscordLogSnapshot.DISABLED, System.currentTimeMillis() + 60_000))
            DiscordLogSnapshot.DISABLED
        }
    }

    /** Drops the snapshot; the next [snapshot] call reads from the DB again. */
    fun invalidate() {
        generation.incrementAndGet()
        cache.set(null)
    }

    private fun build(): DiscordLogSnapshot {
        // Read only, create nothing: without a row the defaults apply (= logs off).
        val config = repository.findFirst() ?: DiscordLogConfig()
        val stored = eventSettingRepository.findAll().associateBy { it.eventKey }
        val targets = buildMap {
            for (type in DiscordLogEventType.entries) {
                val row = rowFor(type, stored[type.name])
                if (!row.enabled) continue
                val channel = if (row.channelId != 0L) row.channelId else config.defaultChannelId
                if (channel == 0L) continue
                put(type, DiscordLogTarget(channel, row.includeOwnBot))
            }
        }
        return DiscordLogSnapshot(
            enabled = config.enabled,
            defaultChannelId = config.defaultChannelId,
            ignoreBots = config.ignoreBots,
            ignoredChannelIds = config.ignoredChannelIds.toSet(),
            ignoredCategoryIds = config.ignoredCategoryIds.toSet(),
            ignoredRoleIds = config.ignoredRoleIds.toSet(),
            messageCacheEnabled = config.messageCacheEnabled,
            messageCacheRetentionDays = config.messageCacheRetentionDays.coerceIn(MIN_RETENTION_DAYS, MAX_RETENTION_DAYS),
            resolveDeleteActor = config.resolveDeleteActor,
            targets = targets,
        )
    }

    private fun rowFor(type: DiscordLogEventType, setting: DiscordLogEventSetting?): DiscordLogEventRow =
        if (setting == null) {
            DiscordLogEventRow(type, type.defaultEnabled, 0L, type.defaultIncludeOwnBot)
        } else {
            DiscordLogEventRow(type, setting.enabled, setting.channelId, setting.includeOwnBot)
        }

    companion object {
        const val MIN_RETENTION_DAYS = 1
        const val MAX_RETENTION_DAYS = 30
        const val DEFAULT_RETENTION_DAYS = 7
    }
}
