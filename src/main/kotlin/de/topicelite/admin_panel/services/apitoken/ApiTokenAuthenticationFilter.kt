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
 * Bearer-Anmeldung für `/api/v1/…`. Läuft **nur** in `SecurityConfig.apiSecurityFilterChain`.
 *
 * ⚠️ Bewusst **kein** `@Component`: Spring Boot registriert jede Filter-Bean zusätzlich als Servlet-Filter
 * für **alle** Pfade. Der Filter wird in der Security-Konfiguration von Hand erzeugt.
 *
 * Reihenfolge der Prüfung: Header → Token (`ApiTokenService.authenticate`) → Rate-Limit → Anfrage →
 * Protokoll. Scopes prüft danach die `authorizeHttpRequests`-Regel des Endpunkts.
 */
class ApiTokenAuthenticationFilter(
    private val apiTokenService: ApiTokenService,
    private val rateLimiter: ApiTokenRateLimiter,
) : OncePerRequestFilter() {

    private val log = LoggerFactory.getLogger(ApiTokenAuthenticationFilter::class.java)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        // Stand der API an jeder Antwort, auch an 401/429 (ApiChanges)
        response.setHeader(ApiChanges.HEADER, ApiChanges.REVISION.toString())
        val ip = ClientAddress.of(request)
        val userAgent = request.getHeader(HttpHeaders.USER_AGENT)
        val path = request.requestURI
        val header = request.getHeader(HttpHeaders.AUTHORIZATION)
        val raw = header?.takeIf { it.length > 7 && it.regionMatches(0, "Bearer ", 0, 7, ignoreCase = true) }
            ?.substring(7)?.trim()
        if (raw == null) {
            ApiErrors.write(response, 401, "MISSING_TOKEN", "Header „Authorization: Bearer tep_…“ fehlt.")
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
                    ApiErrors.write(response, 429, "RATE_LIMITED", "Zu viele Anfragen. In $retryAfter s erneut versuchen.")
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
        /** Controller setzen das, damit das Protokoll die betroffene Anfrage-ID kennt. */
        const val TARGET_ID_ATTRIBUTE = "de.topicelite.admin_panel.apiTargetId"

        /** Kurzer Text fürs Protokoll, z. B. der Fehler-Code einer abgewiesenen Anlage. */
        const val DETAIL_ATTRIBUTE = "de.topicelite.admin_panel.apiDetail"
    }
}
