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

/** Eine Zeile der Ereignis-Tabelle auf `/admin/discord/logs` (fehlende DB-Zeile = Enum-Vorgaben). */
data class DiscordLogEventRow(
    val type: DiscordLogEventType,
    val enabled: Boolean,
    /** 0 = Standard-Kanal. */
    val channelId: Long,
    val includeOwnBot: Boolean,
)

/** Wohin ein Ereignis geht: tatsächlicher Kanal (Standard schon aufgelöst) + Bot-Filter. */
data class DiscordLogTarget(val channelId: Long, val includeOwnBot: Boolean)

/**
 * Unveränderlicher Stand der Log-Konfiguration für die Laufzeit (Listener, Dispatcher, Cache).
 * [targets] enthält nur aktive Ereignisse mit auflösbarem Kanal.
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
    /** `null`, wenn Logs aus sind, das Ereignis aus ist oder kein Kanal (auch kein Standard) gesetzt ist. */
    fun target(type: DiscordLogEventType): DiscordLogTarget? {
        if (!enabled) return null
        val target = targets[type] ?: return null
        return if (target.channelId != 0L) target else null
    }

    /** Alle Kanäle, in die geloggt wird — deren Nachrichten werden nie gecacht/geloggt (keine Schleife). */
    val logChannelIds: Set<Long> = buildSet {
        if (defaultChannelId != 0L) add(defaultChannelId)
        targets.values.forEach { if (it.channelId != 0L) add(it.channelId) }
    }

    companion object {
        /** Rückfall bei DB-Fehlern: loggt nichts, cacht nichts. */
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
 * Konfiguration der Discord-Logs. Die Laufzeit liest **nur** [snapshot], so trifft kein
 * Gateway-Event die DB. [save] und [saveEventRows] sind bewusst **nicht** `@Transactional`: erst
 * nach dem Commit wird der Snapshot verworfen, sonst hielte ein paralleler Neuaufbau den alten Stand fest.
 */
@Service
class DiscordLogConfigService(
    private val repository: DiscordLogConfigRepository,
    private val eventSettingRepository: DiscordLogEventSettingRepository,
) {

    private val logger = logger()

    /** Snapshot + Generation, unter der er gebaut wurde; [expiresAt] nur beim Fehler-Rückfall gesetzt. */
    private class CachedSnapshot(val generation: Long, val snapshot: DiscordLogSnapshot, val expiresAt: Long = Long.MAX_VALUE)

    private val cache = AtomicReference<CachedSnapshot?>(null)
    private val generation = AtomicLong(0)

    /** findOrCreate — legt beim ersten Aufruf die Zeile mit den Vorgaben an (Logs aus). */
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
        snapshot() // gleich hier im HTTP-Thread neu aufbauen, nicht erst beim nächsten Event
        return saved
    }

    /** Alle Ereignisse in Enum-Reihenfolge; fehlende Zeilen mit Vorgaben, unbekannte DB-Schlüssel ignoriert. */
    fun eventRows(): List<DiscordLogEventRow> {
        val stored = eventSettingRepository.findAll().associateBy { it.eventKey }
        return DiscordLogEventType.entries.map { type -> rowFor(type, stored[type.name]) }
    }

    /** Upsert je `eventKey = type.name`. */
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
     * Aktueller Stand für die Laufzeit. Thread-sicher, baut bei Bedarf neu auf und wirft nie —
     * bei einem DB-Fehler kommt [DiscordLogSnapshot.DISABLED] (neuer Versuch nach einer Minute).
     */
    fun snapshot(): DiscordLogSnapshot {
        val gen = generation.get()
        val cached = cache.get()
        if (cached != null && cached.generation == gen && System.currentTimeMillis() < cached.expiresAt) {
            return cached.snapshot
        }
        return try {
            val built = build()
            // Generation von VOR dem Lesen merken: wurde inzwischen gespeichert, passt sie nicht
            // mehr und der nächste Aufruf baut erneut — ein veralteter Stand bleibt nie hängen.
            cache.set(CachedSnapshot(gen, built))
            built
        } catch (e: Exception) {
            logger.warn("Discord logs: configuration not readable, logs off for now: {}", e.message)
            cache.set(CachedSnapshot(gen, DiscordLogSnapshot.DISABLED, System.currentTimeMillis() + 60_000))
            DiscordLogSnapshot.DISABLED
        }
    }

    /** Verwirft den Snapshot; der nächste [snapshot]-Aufruf liest neu aus der DB. */
    fun invalidate() {
        generation.incrementAndGet()
        cache.set(null)
    }

    private fun build(): DiscordLogSnapshot {
        // Nur lesen, nichts anlegen: ohne Zeile gelten die Vorgaben (= Logs aus)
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
