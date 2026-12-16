package de.topicelite.admin_panel.setup

import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Limits wrong setup codes per IP: at most [MAX_FAILURES] within [WINDOW]. The 5th failure locks
 * the IP for one minute, every further lock doubles the time (up to [MAX_LOCK]). A correct code
 * clears the IP. Kept in memory: a restart resets it, but a restart also issues a new code.
 */
@Component
class SetupAttemptLimiter internal constructor(private val clock: () -> Instant) {

    constructor() : this({ Instant.now() })

    private class State {
        val failures = ArrayDeque<Instant>()
        var lockedUntil: Instant? = null
        var locks = 0
    }

    private val states = ConcurrentHashMap<String, State>()

    /** Seconds until [ip] may try again, `null` if it may try now. */
    fun lockedFor(ip: String): Long? {
        val state = states[ip] ?: return null
        synchronized(state) {
            val until = state.lockedUntil ?: return null
            val now = clock()
            if (!until.isAfter(now)) return null
            return maxOf(1L, Duration.between(now, until).toSeconds())
        }
    }

    /** Counts a wrong code; returns the lock in seconds if this failure triggered one. */
    fun recordFailure(ip: String): Long? {
        val state = states.computeIfAbsent(ip) { State() }
        synchronized(state) {
            val now = clock()
            val cutoff = now.minus(WINDOW)
            while (state.failures.isNotEmpty() && !state.failures.first().isAfter(cutoff)) state.failures.removeFirst()
            state.failures.addLast(now)
            if (state.failures.size < MAX_FAILURES) return null
            val lock = FIRST_LOCK.multipliedBy(1L shl minOf(state.locks, 10)).let { if (it > MAX_LOCK) MAX_LOCK else it }
            state.locks++
            state.failures.clear()
            state.lockedUntil = now.plus(lock)
            return lock.toSeconds()
        }
    }

    fun recordSuccess(ip: String) {
        states.remove(ip)
    }

    companion object {
        const val MAX_FAILURES = 5
        val WINDOW: Duration = Duration.ofMinutes(1)
        val FIRST_LOCK: Duration = Duration.ofMinutes(1)
        val MAX_LOCK: Duration = Duration.ofHours(1)
    }
}
