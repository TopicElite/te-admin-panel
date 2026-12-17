package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * Throttles Discord notifications about CheaterStats errors.
 * - **A new error kind alerts immediately.** The key is `(endpoint, error type)`, so a 401 on
 *   `checkUser` does not suppress an alert about a 500 on `threadscore`.
 * - **The same error kind at most once per [interval]**, otherwise an outage floods the channel.
 *
 * In-memory, so per running instance; after a restart the first occurrence alerts again (intended).
 */
@Component
class CheaterStatsAlertThrottle {

    private val interval: Duration = Duration.ofHours(1)

    private val lastAlert = ConcurrentHashMap<Pair<CheaterStatsEndpoint, CheaterStatsErrorType>, LocalDateTime>()
    private val down = ConcurrentHashMap<CheaterStatsEndpoint, Boolean>()

    /** Check and record in one step so two concurrent connects do not both post. */
    fun shouldAlert(endpoint: CheaterStatsEndpoint, type: CheaterStatsErrorType): Boolean {
        val now = utcNow()
        val key = endpoint to type
        var allowed = false
        lastAlert.compute(key) { _, previous ->
            if (previous == null || Duration.between(previous, now) >= interval) {
                allowed = true
                now
            } else {
                previous
            }
        }
        if (allowed) down[endpoint] = true
        return allowed
    }

    /** `true` only if the endpoint was considered down before, so the all-clear goes out exactly once. */
    fun markRecovered(endpoint: CheaterStatsEndpoint): Boolean {
        val wasDown = down.put(endpoint, false) == true
        if (wasDown) lastAlert.keys.removeIf { it.first == endpoint }
        return wasDown
    }

    fun isDown(endpoint: CheaterStatsEndpoint): Boolean = down[endpoint] == true
}
