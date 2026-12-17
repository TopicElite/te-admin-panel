package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.exceptions.CheaterStatsRateLimitExceededException
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Throttles **manual** CheaterStats checks from the panel; every click costs tokens from the
 * purchased quota. Two independent limits, both must pass:
 * 1. **Per person**: [PER_USER_LIMIT] checks in [PER_USER_WINDOW_SECONDS] s.
 * 2. **Per (person, player, endpoint)**: at most one every [PER_TARGET_COOLDOWN_SECONDS] s; the
 *    same check returns the same result anyway but costs again.
 *
 * In-memory, so per running instance; enough for cost protection.
 */
@Component
class CheaterStatsRateLimiter {

    private val perUser = ConcurrentHashMap<Long, ArrayDeque<Instant>>()
    private val perTarget = ConcurrentHashMap<String, Instant>()

    /** Throws [CheaterStatsRateLimitExceededException] with a message usable directly as an error banner. */
    fun checkAndRecord(webUserId: Long, targetDiscordId: DiscordId, endpoint: CheaterStatsEndpoint) {
        val now = Instant.now()

        val targetKey = "$webUserId:$targetDiscordId:${endpoint.name}"
        val lastForTarget = perTarget[targetKey]
        if (lastForTarget != null && lastForTarget.isAfter(now.minusSeconds(PER_TARGET_COOLDOWN_SECONDS))) {
            val waitSeconds = PER_TARGET_COOLDOWN_SECONDS - (now.epochSecond - lastForTarget.epochSecond)
            throw CheaterStatsRateLimitExceededException(
                UiMessage("user.cs.rate.target", waitSeconds, endpoint.tokenCost)
            )
        }

        val queue = perUser.getOrPut(webUserId) { ArrayDeque() }
        synchronized(queue) {
            val cutoff = now.minusSeconds(PER_USER_WINDOW_SECONDS)
            while (queue.isNotEmpty() && queue.first() < cutoff) queue.removeFirst()
            if (queue.size >= PER_USER_LIMIT) {
                throw CheaterStatsRateLimitExceededException(
                    UiMessage("user.cs.rate.user", PER_USER_LIMIT, PER_USER_WINDOW_SECONDS / 60)
                )
            }
            queue.addLast(now)
        }

        // Recorded only after the per-person limit: otherwise a rejected call would start the
        // target cooldown without any check having run.
        perTarget[targetKey] = now
    }

    companion object {
        const val PER_USER_LIMIT = 10
        const val PER_USER_WINDOW_SECONDS = 300L
        const val PER_TARGET_COOLDOWN_SECONDS = 60L
    }
}
