package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.exceptions.SanctionRateLimitExceededException
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

@Component
class SanctionRateLimiter {

    private val window = ConcurrentHashMap<Long, ArrayDeque<Instant>>()
    private val limit = 5
    private val windowSeconds = 60L

    fun checkAndRecord(userId: Long) {
        val now = Instant.now()
        val cutoff = now.minusSeconds(windowSeconds)
        val queue = window.getOrPut(userId) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty() && queue.first() < cutoff) queue.removeFirst()
            if (queue.size >= limit) throw SanctionRateLimitExceededException()
            queue.addLast(now)
        }
    }
}