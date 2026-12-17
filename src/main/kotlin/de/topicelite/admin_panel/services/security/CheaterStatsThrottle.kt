package de.topicelite.admin_panel.services.security

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * The **outgoing** brake in front of CheaterStats: one send rate for all panel calls. Not to be
 * confused with [CheaterStatsRateLimiter], which throttles clicks in the panel.
 *
 * Otherwise the connects of a restart wave would go out as a burst, CheaterStats answers 429, and
 * a 429 is fail-open: the player gets in unchecked. Each caller therefore reserves a send slot
 * up front ([reserve]); a real rate limit pushes **all** following calls back via [penalize], so
 * the rate self-corrects without a known limit. The interval comes per call from
 * `CheaterStatsConfig.minRequestIntervalMs`, because the real limit is unknown.
 *
 * In-memory, so per running instance.
 */
@Component
class CheaterStatsThrottle {

    private val logger = LoggerFactory.getLogger(CheaterStatsThrottle::class.java)

    private val lock = Any()

    /**
     * Earliest time for the next call. `nanoTime`, not wall clock: an NTP jump would otherwise
     * cancel the rate or release all waiters at once.
     */
    private var nextSlotAtNanos: Long = 0L

    /**
     * @param maxWaitMs how long the caller can wait at most; in the connect path a player waits on
     *   the connect screen meanwhile.
     * @return wait in milliseconds until the reserved slot, or `null` if the next slot is further
     *   away than [maxWaitMs]. **`null` consumes no slot**: the caller should not send at all
     *   rather than run into a 429.
     */
    fun reserve(minIntervalMs: Long, maxWaitMs: Long): Long? = synchronized(lock) {
        val now = System.nanoTime()
        val slot = maxOf(now, nextSlotAtNanos)
        val waitMs = (slot - now) / 1_000_000
        if (waitMs > maxWaitMs) return null

        nextSlotAtNanos = slot + minIntervalMs.coerceAtLeast(0) * 1_000_000
        waitMs
    }

    /** After a real rate limit; otherwise parallel connects keep running into it and extend the penalty. */
    fun penalize(seconds: Long) = synchronized(lock) {
        val until = System.nanoTime() + seconds.coerceAtLeast(0) * 1_000_000_000
        if (until > nextSlotAtNanos) {
            nextSlotAtNanos = until
            logger.warn("CheaterStats: rate limit — next call in {} s at the earliest", seconds)
        }
    }

    /** How long the next call would currently have to wait. For diagnostics and tests. */
    fun currentWaitMs(): Long = synchronized(lock) {
        ((nextSlotAtNanos - System.nanoTime()) / 1_000_000).coerceAtLeast(0)
    }
}
