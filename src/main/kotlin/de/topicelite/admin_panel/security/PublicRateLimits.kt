package de.topicelite.admin_panel.security

import org.springframework.stereotype.Component
import java.time.Instant

/**
 * Rate limits per client address for what anyone can reach without a login (`docs/security.md`):
 * - **login:** starting a login (`/oauth2/authorization/…`) and the provider's callback (`/login/oauth2/code/…`),
 * - **setup:** every request to `/setup` and below; wrong codes are limited further by `SetupAttemptLimiter`,
 * - **bridge:** only *failed* requests to `/api/fivem/…` and `/api/internal/…` (no or wrong signature, replay, wrong address).
 *   The game server sends many requests with the right key; those are never counted.
 *
 * Addresses come from `ClientAddress`. The API tokens have their own limits (`ApiTokenRateLimiter`).
 */
@Component
class PublicRateLimits internal constructor(clock: () -> Instant) {

    constructor() : this({ Instant.now() })

    private val limiter = SlidingWindowRateLimiter(clock)

    /** Counts a login request; seconds to wait if it is one too many, otherwise `null`. */
    fun login(ip: String): Long? = limiter.tryAcquire("login:$ip", LOGIN_PER_MINUTE, MINUTE)

    /** Counts a setup request; seconds to wait if it is one too many, otherwise `null`. */
    fun setup(ip: String): Long? = limiter.tryAcquire("setup:$ip", SETUP_PER_MINUTE, MINUTE)

    /** Seconds [ip] must wait after too many failed bridge requests, otherwise `null`. Does not count. */
    fun bridgeBlockedFor(ip: String): Long? = limiter.blockedFor(bridgeKey(ip), BRIDGE_FAILURES_PER_MINUTE, MINUTE)

    /** Counts a bridge request without a valid signature, replayed, or from a wrong address. */
    fun bridgeFailure(ip: String) {
        limiter.tryAcquire(bridgeKey(ip), BRIDGE_FAILURES_PER_MINUTE, MINUTE)
    }

    private fun bridgeKey(ip: String) = "bridge-failure:$ip"

    companion object {
        const val LOGIN_PER_MINUTE = 30
        const val SETUP_PER_MINUTE = 30
        const val BRIDGE_FAILURES_PER_MINUTE = 10
        private const val MINUTE = 60L
    }
}
