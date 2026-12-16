package de.topicelite.admin_panel.driver.handler

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Notes the HTTP method of the request as the client sent it, before any filter or wrapper can change what
 * `request.method` answers. The error dispatch reads it ([PanelErrorController]), so a failed `POST` is logged as
 * `POST` and not with the method the error dispatch reports.
 */
class OriginalMethodFilter : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        request.setAttribute(ATTRIBUTE, request.method)
        chain.doFilter(request, response)
    }

    companion object {
        const val ATTRIBUTE = "te.originalMethod"

        /** The method the client sent; the request's own method when the filter did not run (tests, direct calls). */
        fun of(request: HttpServletRequest): String = request.getAttribute(ATTRIBUTE) as? String ?: request.method
    }
}

@Configuration
class OriginalMethodFilterConfig {
    @Bean
    fun originalMethodFilter(): FilterRegistrationBean<OriginalMethodFilter> =
        FilterRegistrationBean(OriginalMethodFilter()).apply {
            order = Ordered.HIGHEST_PRECEDENCE
            addUrlPatterns("/*")
        }
}
