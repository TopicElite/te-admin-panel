package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.entities.FiveMApiEvent
import de.topicelite.admin_panel.repositories.FiveMApiEventRepository
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/**
 * Zeitpunkt und Duplikat-Erkennung für die Ereignisse aus der Warteschlange von `te_bridge`
 * (Join/Leave, Charakter-Login/-Logout, Duty, Einreise, Admin-Log, Banns, Anticheat-Medien,
 * Whitelist-Import).
 *
 * Beide Felder (`occurredAt`, `eventId`) sind optional: ein alter te_bridge-Stand schickt sie
 * nicht, dann gilt „jetzt" und es gibt keine Duplikat-Prüfung.
 */
@Service
class FiveMApiEventService(
    private val repository: FiveMApiEventRepository,
    transactionManager: PlatformTransactionManager,
) {

    private val logger = LoggerFactory.getLogger(FiveMApiEventService::class.java)
    private val tx = TransactionTemplate(transactionManager)

    /**
     * @param live `false` = nachgeliefert (älter als [LIVE_WINDOW]). Dann keine Live-Effekte:
     *   kein SSE-Push, keine Beobachtungs-Meldung in Discord.
     */
    data class EventTime(val timestamp: LocalDateTime, val live: Boolean)

    fun eventTime(occurredAtMs: Long?): EventTime {
        val now = utcNow()
        if (occurredAtMs == null || occurredAtMs <= 0) return EventTime(now, true)
        val occurred = SystemTime.fromInstant(Instant.ofEpochMilli(occurredAtMs))
        // Spielserver und Panel laufen auf demselben Host — eine Zeit in der Zukunft ist ein
        // Uhrfehler, nicht ein echter Zeitpunkt.
        if (occurred.isAfter(now)) return EventTime(now, true)
        return EventTime(occurred, Duration.between(occurred, now) < LIVE_WINDOW)
    }

    /**
     * Führt [block] in **einer** Transaktion mit dem Vermerk der [eventId] aus — scheitert [block],
     * fällt auch der Vermerk weg und die Wiederholung aus FiveM wird verarbeitet.
     * Gibt `null` zurück, wenn die eventId schon verarbeitet ist (Duplikat).
     *
     * Kommen zwei gleiche Meldungen gleichzeitig (Timeout in FiveM, erste noch in Arbeit), wartet
     * der zweite INSERT auf die Sperre der ersten und scheitert am Primärschlüssel → 500 → FiveM
     * wiederholt → dann greift `existsById`.
     */
    fun <T : Any> once(eventId: String?, eventType: String, time: EventTime, block: () -> T): T? = tx.execute<T?> {
        val id = eventId?.trim()?.take(64)
        if (!id.isNullOrEmpty()) {
            if (repository.existsById(id)) {
                logger.info("[FiveM event] {} {} already processed — duplicate discarded", eventType, id)
                return@execute null
            }
            repository.saveAndFlush(FiveMApiEvent(eventId = id, eventType = eventType, occurredAt = time.timestamp))
        }
        if (!time.live) {
            logger.info("[FiveM event] {} delivered late, happened at {}", eventType, time.timestamp)
        }
        block()
    }

    /** 03:35 Berlin, abseits der belegten Slots. Wiederholungen kommen nur innerhalb eines Ausfalls. */
    @BelongsToModule("panel")
    @Scheduled(cron = "0 35 3 * * *")
    @Transactional
    fun cleanup() {
        try {
            val deleted = repository.deleteByReceivedAtBefore(utcNow().minusDays(RETENTION_DAYS))
            if (deleted > 0) logger.info("[FiveM event] deleted {} entries older than {} days", deleted, RETENTION_DAYS)
        } catch (e: Exception) {
            logger.warn("[FiveM event] cleanup failed: {}", e.message)
        }
    }

    companion object {
        /** Bis zu diesem Alter gilt ein Ereignis als live (normale Laufzeit liegt im Millisekundenbereich). */
        val LIVE_WINDOW: Duration = Duration.ofSeconds(60)
        const val RETENTION_DAYS = 14L
    }
}
