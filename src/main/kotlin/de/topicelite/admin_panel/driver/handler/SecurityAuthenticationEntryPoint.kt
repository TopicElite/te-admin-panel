package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.utils.ClientAddress
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.stereotype.Component

@Component
class SecurityAuthenticationEntryPoint : AuthenticationEntryPoint {

    private val logger = LoggerFactory.getLogger(SecurityAuthenticationEntryPoint::class.java)

    override fun commence(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authException: AuthenticationException
    ) {
        val ip = ClientAddress.of(request)
        val userAgent = request.getHeader("User-Agent") ?: "unknown"
        val method = request.method
        val url = request.requestURL.toString() + (request.queryString?.let { "?$it" } ?: "")
        val sessionId = request.getSession(false)?.id ?: "no-session"

        logger.debug(
            "UNAUTHENTICATED ACCESS | IP: {} | Method: {} | URL: {} | Session: {} | Reason: {} | User-Agent: {}",
            ip, method, url, sessionId, authException.message, userAgent
        )

        if (!response.isCommitted) {
            response.sendRedirect("/login")
        }
    }
}
