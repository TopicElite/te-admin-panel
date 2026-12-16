package de.topicelite.admin_panel.setup

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Setup mode: while no login provider is configured, every request except `/setup` and the static
 * resources is sent to `/setup` (pages) or answered with 503 (`/api/…`). Runs before Spring Security,
 * so nobody lands on a login page that cannot work yet.
 */
class SetupModeFilter(private val setupService: SetupService) : OncePerRequestFilter() {

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val path = request.requestURI.removePrefix(request.contextPath)
        if (!setupService.isSetupMode() || isAllowed(path)) {
            chain.doFilter(request, response)
            return
        }
        if (path.startsWith("/api/")) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Panel is in setup mode")
        } else {
            response.sendRedirect(request.contextPath + "/setup")
        }
    }

    companion object {
        private val ALLOWED_PREFIXES = listOf("/setup/", "/css/", "/js/", "/images/", "/pictures/", "/branding/", "/vendor/")
        private val ALLOWED_PATHS = setOf("/setup", "/error", "/favicon.ico")

        fun isAllowed(path: String): Boolean = path in ALLOWED_PATHS || ALLOWED_PREFIXES.any(path::startsWith)
    }
}

@Configuration
class SetupModeFilterConfig {
    @Bean
    fun setupModeFilter(setupService: SetupService): FilterRegistrationBean<SetupModeFilter> =
        FilterRegistrationBean(SetupModeFilter(setupService)).apply {
            // Before the Spring Security filter chain (its order is SecurityFilterProperties.DEFAULT_FILTER_ORDER)
            order = SecurityFilterProperties.DEFAULT_FILTER_ORDER - 10
            addUrlPatterns("/*")
        }
}
