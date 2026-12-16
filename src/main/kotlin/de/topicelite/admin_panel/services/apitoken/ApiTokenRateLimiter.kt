package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.security.SlidingWindowRateLimiter
import org.springframework.stereotype.Component
import java.time.Instant

/**
 * Sliding window per key (e.g. `req:<tokenId>`, `create:<tokenId>`), the same one as for login, setup and
 * the bridge ([SlidingWindowRateLimiter]). A restart of the panel resets the counters — acceptable.
 */
@Component
class ApiTokenRateLimiter internal constructor(clock: () -> Instant) : SlidingWindowRateLimiter(clock) {

    // Spring nimmt den parameterlosen Konstruktor; der mit Uhr ist für Tests
    constructor() : this({ Instant.now() })

    companion object {
        /** Alle Anfragen eines Tokens. */
        const val REQUESTS_PER_MINUTE = 60
        /** Neue Deploy-Anfragen eines Tokens. */
        const val CREATES_PER_HOUR = 10
    }
}
