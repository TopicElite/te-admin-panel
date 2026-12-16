package de.topicelite.admin_panel.security

import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Sliding window in memory, per key (e.g. `login:<ip>`, `req:<tokenId>`). A restart of the panel resets
 * the counters, which is acceptable. Windows that ran out are dropped every [PURGE_EVERY] calls, so keys
 * from many addresses do not pile up.
 */
open class SlidingWindowRateLimiter(private val clock: () -> Instant) {

    private class Window(val seconds: Long) {
        val hits = ArrayDeque<Instant>()
    }

    private val windows = ConcurrentHashMap<String, Window>()
    private val calls = AtomicInteger()

    /** `null` = allowed (and counted); otherwise seconds until the next free slot (for `Retry-After`). */
    fun tryAcquire(key: String, limit: Int, windowSeconds: Long): Long? = check(key, limit, windowSeconds, count = true)

    /** Like [tryAcquire], but does not count: is [key] blocked right now? */
    fun blockedFor(key: String, limit: Int, windowSeconds: Long): Long? = check(key, limit, windowSeconds, count = false)

    private fun check(key: String, limit: Int, windowSeconds: Long, count: Boolean): Long? {
        val now = clock()
        if (calls.incrementAndGet() % PURGE_EVERY == 0) purge(now)
        val window = if (count) windows.getOrPut(key) { Window(windowSeconds) } else windows[key] ?: return null
        synchronized(window) {
            trim(window, now.minusSeconds(windowSeconds))
            if (window.hits.size >= limit) {
                val freeAt = window.hits.first().plusSeconds(windowSeconds)
                return maxOf(1L, freeAt.epochSecond - now.epochSecond)
            }
            if (count) window.hits.addLast(now)
            return null
        }
    }

    private fun trim(window: Window, cutoff: Instant) {
        while (window.hits.isNotEmpty() && window.hits.first() <= cutoff) window.hits.removeFirst()
    }

    private fun purge(now: Instant) {
        windows.entries.removeIf { (_, window) ->
            synchronized(window) {
                trim(window, now.minusSeconds(window.seconds))
                window.hits.isEmpty()
            }
        }
    }

    private companion object {
        const val PURGE_EVERY = 1024
    }
}
