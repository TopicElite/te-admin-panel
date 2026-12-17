package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import de.topicelite.admin_panel.utils.connectionManagerWithConnectTimeout
import org.apache.hc.client5.http.config.RequestConfig
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.core5.util.Timeout
import org.slf4j.LoggerFactory
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * The only place that talks HTTP to CheaterStats.
 *
 * ## `NOT_SUPPORTED` is essential
 * The call runs in the connect path, and `PlayerConnectService` is `@Transactional` class-wide.
 * Without suspending the transaction, every HTTP call (plus throttle wait) would hold an open DB
 * transaction for the duration of the response.
 *
 * For this to work the class takes **only primitives** and returns **raw strings**: a JPA entity
 * passed in would fail on lazy access while the transaction is suspended. Persisting happens at
 * the caller.
 *
 * ## Error mapping
 * 4xx is a **rejection** (our problem: token, quota, rate limit), anything else an **outage**.
 * Only an outage may trigger the cache fallback; [CheaterStatsErrorType.allowsFallback] decides.
 */
@Service
class CheaterStatsApiClient(
    private val throttle: CheaterStatsThrottle,
) {

    private val logger = LoggerFactory.getLogger(CheaterStatsApiClient::class.java)

    /** Timeouts are mandatory: the call blocks a player on the connect screen. */
    private val restClient = RestClient.builder()
        .requestFactory(HttpComponentsClientHttpRequestFactory(
            HttpClients.custom()
                .setConnectionReuseStrategy { _, _, _ -> false }
                .setConnectionManager(connectionManagerWithConnectTimeout(Timeout.ofSeconds(CONNECT_TIMEOUT_SECONDS)))
                .setDefaultRequestConfig(
                    RequestConfig.custom()
                        .setResponseTimeout(Timeout.ofSeconds(RESPONSE_TIMEOUT_SECONDS))
                        .build()
                )
                .build()
        ))
        .build()

    /**
     * Calls an endpoint and returns the **raw** response.
     *
     * Deliberately no `body<T>()`: a schema error would arrive as the same exception as a network
     * error. The caller parses, so a failure shows up as [CheaterStatsErrorType.PARSE_ERROR].
     *
     * @param extraParams additional query parameters (`game` for `threadscore`, `keyword` for
     *   `checkMessages`). Values are URL-encoded; `keyword` is free text from the UI.
     * @param queryParamOverride overrides the default parameter name; needed for `ws`, which takes
     *   `discordId`, `license` or `name`.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun call(
        endpoint: CheaterStatsEndpoint,
        baseUrl: String,
        apiToken: String,
        queryValue: String?,
        extraParams: Map<String, String> = emptyMap(),
        queryParamOverride: String? = null,
        minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
        maxThrottleWaitMs: Long = DEFAULT_MAX_THROTTLE_WAIT_MS,
    ): CheaterStatsCallResult = callUrl(
        endpoint = endpoint,
        url = buildUrl(endpoint, baseUrl, queryValue, extraParams, queryParamOverride),
        apiToken = apiToken,
        minIntervalMs = minIntervalMs,
        maxThrottleWaitMs = maxThrottleWaitMs,
    )

    /**
     * Like [call], but with a **ready-made** URL (for `checkUser`). All endpoints go through this
     * one client so each gets throttling, retry and error mapping.
     *
     * ## Flow
     * 1. Reserve a send slot and wait for it. If the slot is further away than
     *    [maxThrottleWaitMs], nothing is sent ([CheaterStatsCallResult.Skipped]): a predictable 429
     *    only extends the penalty.
     * 2. Call.
     * 3. On a real rate limit, read `retry_after_seconds`, delay the throttle for **everyone** and
     *    retry **exactly once**, but only if the wait is short and the caller's budget allows it.
     *
     * @param maxThrottleWaitMs total waiting budget (send slot + retry). In the connect path a
     *   player is waiting on the connect screen.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun callUrl(
        endpoint: CheaterStatsEndpoint,
        url: String,
        apiToken: String,
        minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
        maxThrottleWaitMs: Long = DEFAULT_MAX_THROTTLE_WAIT_MS,
    ): CheaterStatsCallResult {
        val deadlineNanos = System.nanoTime() + maxThrottleWaitMs * NANOS_PER_MILLI

        val waitMs = throttle.reserve(minIntervalMs, maxThrottleWaitMs)
        if (waitMs == null) {
            // Deliberate skip, not an error: not recorded and rejects nobody.
            logger.warn(
                "CheaterStats {} skipped: next send slot is more than {} ms away (throttle/rate limit)",
                endpoint.path, maxThrottleWaitMs,
            )
            return CheaterStatsCallResult.Skipped("Sendetakt: nächster Platz liegt über ${maxThrottleWaitMs} ms entfernt")
        }
        if (waitMs > 0) sleepQuietly(waitMs)

        val first = execute(endpoint, url, apiToken)
        val retryAfter = rateLimitRetryAfter(first) ?: return first

        // Applies globally: the next call from any connect thread waits as well.
        throttle.penalize(retryAfter)

        val remainingMs = (deadlineNanos - System.nanoTime()) / NANOS_PER_MILLI
        val retryWaitMs = retryAfter * MILLIS_PER_SECOND
        if (retryAfter > MAX_RETRY_AFTER_SECONDS || retryWaitMs > remainingMs) {
            logger.warn(
                "CheaterStats {}: rate limit, no retry (retry_after={}s, remaining budget={}ms)",
                endpoint.path, retryAfter, remainingMs,
            )
            return first
        }

        logger.info("CheaterStats {}: rate limit, retry in {}s", endpoint.path, retryAfter)
        sleepQuietly(retryWaitMs)
        return execute(endpoint, url, apiToken)
    }

    /** A single HTTP attempt, without throttle or retry. */
    private fun execute(endpoint: CheaterStatsEndpoint, url: String, apiToken: String): CheaterStatsCallResult =
        try {
            val body = restClient.get()
                .uri(URI.create(url))
                .header("Authorization", apiToken)
                .header("User-Agent", "Mozilla/5.0 (compatible; TE-AdminPanel/1.0)")
                .retrieve()
                .body(String::class.java) ?: ""
            CheaterStatsCallResult.Success(body, HTTP_OK)
        } catch (e: HttpClientErrorException) {
            val status = e.statusCode.value()
            val body = e.responseBodyAsString.take(MAX_ERROR_BODY)
            // For 429 the body decides the type: "quota exhausted" and "too fast" share the
            // status code but need opposite countermeasures.
            val type = CheaterStatsErrorType.fromHttpStatus(status, body)
            logger.warn("CheaterStats {} rejected: HTTP {} ({})", endpoint.path, status, type.displayName)
            CheaterStatsCallResult.Rejected(
                httpStatus = status,
                body = body,
                type = type,
                retryAfterSeconds = parseRetryAfter(e.responseHeaders?.getFirst("Retry-After"), body),
            )
        } catch (e: HttpServerErrorException) {
            CheaterStatsCallResult.Unreachable(
                cause = "HTTP ${e.statusCode.value()}: ${e.responseBodyAsString.take(MAX_CAUSE)}",
                type = CheaterStatsErrorType.SERVER_ERROR,
            )
        } catch (e: RestClientException) {
            // RestClient wraps both timeout and connect failure here; only the cause chain tells
            // them apart.
            val timedOut = generateSequence(e as Throwable) { it.cause }
                .any { it is java.net.SocketTimeoutException }
            CheaterStatsCallResult.Unreachable(
                cause = e.message?.take(MAX_CAUSE) ?: e.javaClass.simpleName,
                type = if (timedOut) CheaterStatsErrorType.TIMEOUT else CheaterStatsErrorType.CONNECT_FAILED,
            )
        }

    /**
     * The wait time from a **real** rate limit, otherwise `null`.
     *
     * `OUT_OF_TOKENS` is excluded despite sharing the status code: waiting does not help, the
     * quota only refills at the next billing date.
     */
    private fun rateLimitRetryAfter(result: CheaterStatsCallResult): Long? {
        if (result !is CheaterStatsCallResult.Rejected) return null
        if (result.type != CheaterStatsErrorType.RATE_LIMITED) return null
        return result.retryAfterSeconds ?: DEFAULT_RETRY_AFTER_SECONDS
    }

    /**
     * Reads the wait time, first from the `Retry-After` header, then from the body.
     *
     * Regex instead of Jackson: the body is a foreign error object, and a schema change there must
     * not end up as a parse error in our error log. No match means the caller's default applies.
     */
    private fun parseRetryAfter(header: String?, body: String?): Long? {
        header?.trim()?.toLongOrNull()?.let { if (it >= 0) return it }
        val match = body?.let { RETRY_AFTER_PATTERN.find(it) } ?: return null
        return match.groupValues[1].toLongOrNull()
    }

    /** Restores the interrupt flag, otherwise shutdown hangs on a call nobody evaluates anymore. */
    private fun sleepQuietly(millis: Long) {
        try {
            Thread.sleep(millis)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /** Public because the error service logs the (redacted) URL. */
    fun buildUrl(
        endpoint: CheaterStatsEndpoint,
        baseUrl: String,
        queryValue: String?,
        extraParams: Map<String, String> = emptyMap(),
        queryParamOverride: String? = null,
    ): String {
        val base = baseUrl.trimEnd('/')
        val params = LinkedHashMap<String, String>()
        val paramName = queryParamOverride ?: endpoint.queryParam
        if (paramName.isNotBlank() && !queryValue.isNullOrBlank()) {
            params[paramName] = queryValue
        }
        params.putAll(extraParams.filterValues { it.isNotBlank() })

        val query = params.entries.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, StandardCharsets.UTF_8)}"
        }
        return if (query.isEmpty()) "$base/${endpoint.path}" else "$base/${endpoint.path}?$query"
    }

    companion object {
        /** Only used without a config (tests); in production the value comes from the DB. */
        const val DEFAULT_MIN_INTERVAL_MS = 400L

        /** Wait limit when the caller gives no budget of its own. */
        const val DEFAULT_MAX_THROTTLE_WAIT_MS = 5_000L

        /** Never wait longer for a retry: a player is waiting on the connect screen. */
        const val MAX_RETRY_AFTER_SECONDS = 3L

        /** When CheaterStats reports a rate limit without a wait time. */
        const val DEFAULT_RETRY_AFTER_SECONDS = 2L

        private const val CONNECT_TIMEOUT_SECONDS = 3L
        private const val RESPONSE_TIMEOUT_SECONDS = 8L
        private const val HTTP_OK = 200
        private const val MAX_ERROR_BODY = 2000
        private const val MAX_CAUSE = 300
        private const val NANOS_PER_MILLI = 1_000_000L
        private const val MILLIS_PER_SECOND = 1000L

        private val RETRY_AFTER_PATTERN = Regex("\"retry_after_seconds\"\\s*:\\s*(\\d+)")
    }
}
