package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.utils.ClientAddress
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Bearer login for `/api/v1/…`. Runs **only** in `SecurityConfig.apiSecurityFilterChain`.
 *
 * Deliberately **not** a `@Component`: Spring Boot also registers every filter bean as a servlet filter for
 * **all** paths. The security configuration creates the filter by hand.
 *
 * Order of checks: header → token (`ApiTokenService.authenticate`) → rate limit → request → log. Scopes are
 * checked afterwards by the endpoint's `authorizeHttpRequests` rule.
 */
class ApiTokenAuthenticationFilter(
    private val apiTokenService: ApiTokenService,
    private val rateLimiter: ApiTokenRateLimiter,
) : OncePerRequestFilter() {

    private val log = LoggerFactory.getLogger(ApiTokenAuthenticationFilter::class.java)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        // API revision on every response, also on 401/429 (ApiChanges)
        response.setHeader(ApiChanges.HEADER, ApiChanges.REVISION.toString())
        val ip = ClientAddress.of(request)
        val userAgent = request.getHeader(HttpHeaders.USER_AGENT)
        val path = request.requestURI
        val header = request.getHeader(HttpHeaders.AUTHORIZATION)
        val raw = header?.takeIf { it.length > 7 && it.regionMatches(0, "Bearer ", 0, 7, ignoreCase = true) }
            ?.substring(7)?.trim()
        if (raw == null) {
            ApiErrors.write(response, 401, "MISSING_TOKEN", "The header “Authorization: Bearer tep_…” is missing.")
            return
        }

        when (val result = apiTokenService.authenticate(raw, ip)) {
            is ApiTokenService.AuthResult.Denied -> {
                result.tokenId?.let { record(it, request.method, path, result.status, ip, userAgent, detail = result.code) }
                ApiErrors.write(response, result.status, result.code, result.message)
            }
            is ApiTokenService.AuthResult.Ok -> {
                val principal = result.principal
                val retryAfter = rateLimiter.tryAcquire(
                    "req:${principal.tokenId}", ApiTokenRateLimiter.REQUESTS_PER_MINUTE, 60,
                )
                if (retryAfter != null) {
                    record(principal.tokenId, request.method, path, 429, ip, userAgent, detail = "RATE_LIMITED")
                    response.setHeader(HttpHeaders.RETRY_AFTER, retryAfter.toString())
                    ApiErrors.write(response, 429, "RATE_LIMITED", "Too many requests. Try again in $retryAfter s.")
                    return
                }
                val context = SecurityContextHolder.createEmptyContext()
                context.authentication = ApiTokenAuthentication(principal)
                SecurityContextHolder.setContext(context)
                try {
                    chain.doFilter(request, response)
                } finally {
                    SecurityContextHolder.clearContext()
                    runCatching { apiTokenService.touch(principal.tokenId, ip) }
                        .onFailure { log.warn("API token {}: last_used not saved: {}", principal.tokenId, it.message) }
                    record(
                        principal.tokenId, request.method, path, response.status, ip, userAgent,
                        targetId = request.getAttribute(TARGET_ID_ATTRIBUTE) as? Long,
                        detail = request.getAttribute(DETAIL_ATTRIBUTE) as? String,
                    )
                }
            }
        }
    }

    private fun record(
        tokenId: Long, method: String, path: String, status: Int, ip: String, userAgent: String?,
        targetId: Long? = null, detail: String? = null,
    ) {
        runCatching { apiTokenService.recordUsage(tokenId, method, path, status, ip, userAgent, targetId, detail) }
            .onFailure { log.warn("API token {}: usage not logged: {}", tokenId, it.message) }
    }

    companion object {
        /** Controllers set this so the log knows the affected request ID. */
        const val TARGET_ID_ATTRIBUTE = "de.topicelite.admin_panel.apiTargetId"

        /** Short text for the log, e.g. the error code of a refused creation. */
        const val DETAIL_ATTRIBUTE = "de.topicelite.admin_panel.apiDetail"
    }
}
