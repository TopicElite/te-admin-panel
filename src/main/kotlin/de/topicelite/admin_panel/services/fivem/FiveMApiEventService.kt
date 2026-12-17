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
 * Event time and duplicate detection for the events from the `te_bridge` queue.
 *
 * Both fields (`occurredAt`, `eventId`) are optional: without them the event counts as "now"
 * and there is no duplicate check.
 */
@Service
class FiveMApiEventService(
    private val repository: FiveMApiEventRepository,
    transactionManager: PlatformTransactionManager,
) {

    private val logger = LoggerFactory.getLogger(FiveMApiEventService::class.java)
    private val tx = TransactionTemplate(transactionManager)

    /**
     * @param live `false` = delivered late (older than [LIVE_WINDOW]); then no live effects:
     *   no SSE push, no watch notification in Discord.
     */
    data class EventTime(val timestamp: LocalDateTime, val live: Boolean)

    fun eventTime(occurredAtMs: Long?): EventTime {
        val now = utcNow()
        if (occurredAtMs == null || occurredAtMs <= 0) return EventTime(now, true)
        val occurred = SystemTime.fromInstant(Instant.ofEpochMilli(occurredAtMs))
        // A time in the future is a clock error, not a real event time.
        if (occurred.isAfter(now)) return EventTime(now, true)
        return EventTime(occurred, Duration.between(occurred, now) < LIVE_WINDOW)
    }

    /**
     * Runs [block] in **one** transaction with the record of [eventId]: if [block] fails, the
     * record is rolled back too and the retry from FiveM gets processed.
     * Returns `null` if the eventId was already processed (duplicate).
     *
     * Two identical concurrent deliveries: the second INSERT waits for the first one's lock and
     * fails on the primary key → 500 → FiveM retries → then `existsById` applies.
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

    /** Retries only arrive within an outage, so old entries are safe to drop. */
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
        /** Up to this age an event counts as live (normal latency is milliseconds). */
        val LIVE_WINDOW: Duration = Duration.ofSeconds(60)
        const val RETENTION_DAYS = 14L
    }
}
