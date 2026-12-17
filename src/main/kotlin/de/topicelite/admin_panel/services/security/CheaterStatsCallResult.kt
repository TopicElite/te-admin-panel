package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.enums.CheaterStatsErrorType

/**
 * Result of a CheaterStats API call. "Did not work" has several states here because the cache
 * fallback rejects new players: right on an outage, wrong on an expired token.
 * [CheaterStatsErrorType.allowsFallback] decides which case allows the fallback, not the caller.
 */
sealed interface CheaterStatsCallResult {

    /** HTTP 2xx. [rawBody] is the unparsed response and goes into the snapshot as is. */
    data class Success(val rawBody: String, val httpStatus: Int) : CheaterStatsCallResult

    /**
     * The API was reachable and answered 4xx, i.e. a problem on **our** side (token, quota, rate
     * limit, bad request). No outage, no cache fallback.
     *
     * @param retryAfterSeconds wait time CheaterStats states for a rate limit (`Retry-After`
     *   header or `retry_after_seconds` in the body). `null` if absent or not a rate limit.
     *   `CheaterStatsApiClient` uses it to delay the throttle.
     */
    data class Rejected(
        val httpStatus: Int,
        val body: String,
        val type: CheaterStatsErrorType,
        val retryAfterSeconds: Long? = null,
    ) : CheaterStatsCallResult

    /**
     * The API was unreachable (timeout, connection refused, 5xx) or its response was unreadable.
     * Only here may the cache fallback apply, and only if [CheaterStatsErrorType.allowsFallback]
     * holds (not for [CheaterStatsErrorType.PARSE_ERROR]: the API works, we just no longer
     * understand it).
     */
    data class Unreachable(
        val cause: String,
        val type: CheaterStatsErrorType,
    ) : CheaterStatsCallResult

    /**
     * Not called at all: endpoint disabled, cost over budget or quota exhausted. Consumes no
     * tokens and is **not** an error; not reported as one.
     */
    data class Skipped(val reason: String) : CheaterStatsCallResult
}
