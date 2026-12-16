package de.topicelite.admin_panel.security

import de.topicelite.admin_panel.utils.ClientAddress
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.OrRequestMatcher
import org.springframework.security.web.util.matcher.RequestMatcher
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Answers 429 with `Retry-After` when an address starts too many logins or setup requests ([PublicRateLimits]).
 * Runs before the setup filter and Spring Security, so a blocked request costs nothing further. The bridge
 * is limited in `FiveMApiKeyFilterService`, because only failed requests count there.
 */
class PublicRateLimitFilter(private val limits: PublicRateLimits) : OncePerRequestFilter() {

    private val log = LoggerFactory.getLogger(PublicRateLimitFilter::class.java)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val retryAfter = countAndCheck(request)
        if (retryAfter == null) chain.doFilter(request, response) else refuse(request, response, retryAfter)
    }

    /** Seconds to wait when the address is over its limit, otherwise `null`. Other paths are not counted. */
    private fun countAndCheck(request: HttpServletRequest): Long? = when {
        LOGIN_PATHS.matches(request) -> limits.login(ClientAddress.of(request))
        SETUP_PATHS.matches(request) -> limits.setup(ClientAddress.of(request))
        else -> null
    }

    private fun refuse(request: HttpServletRequest, response: HttpServletResponse, retryAfter: Long) {
        // DEBUG, not WARN: under a flood every blocked request would write a line
        log.debug("Rate limit: {} {} from {}, retry in {} s", request.method, request.requestURI, ClientAddress.of(request), retryAfter)
        response.setHeader("Retry-After", retryAfter.toString())
        response.sendError(TOO_MANY_REQUESTS, "Zu viele Anfragen. Versuche es in $retryAfter Sekunden erneut.")
    }

    companion object {
        const val TOO_MANY_REQUESTS = 429

        val LOGIN_PATHS: RequestMatcher = OrRequestMatcher(
            PathPatternRequestMatcher.pathPattern("/oauth2/authorization/**"),
            PathPatternRequestMatcher.pathPattern("/login/oauth2/code/**"),
        )
        val SETUP_PATHS: RequestMatcher = OrRequestMatcher(
            PathPatternRequestMatcher.pathPattern("/setup"),
            PathPatternRequestMatcher.pathPattern("/setup/**"),
        )
    }
}

@Configuration
class PublicRateLimitFilterConfig {
    @Bean
    fun publicRateLimitFilter(limits: PublicRateLimits): FilterRegistrationBean<PublicRateLimitFilter> =
        FilterRegistrationBean(PublicRateLimitFilter(limits)).apply {
            order = BEFORE_SETUP_AND_SECURITY
            addUrlPatterns("/*")
        }

    private companion object {
        /** `SetupModeFilter` runs at `DEFAULT_FILTER_ORDER - 10`, the Spring Security chain at `DEFAULT_FILTER_ORDER`. */
        val BEFORE_SETUP_AND_SECURITY =SecurityFilterProperties.DEFAULT_FILTER_ORDER - 20
    }
}
