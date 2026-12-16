package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.utils.ClientAddress
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.AnonymousAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.security.web.csrf.CsrfException
import org.springframework.stereotype.Component

/**
 * 403 of the browser chain. Most of them are no missing right at all but a lost session: the form's CSRF token
 * belongs to a session the panel no longer has (expired, signed out in another tab, or overwritten by a second
 * panel under the same host name). Those go to `/no-access?reason=session` ("signed out, sign in again"), during
 * the setup back to `/setup?sessionLost`; only a signed-in user without the right sees the plain `/no-access`.
 */
@Component
class SecurityAccessDeniedHandler : AccessDeniedHandler {

    private val logger = LoggerFactory.getLogger(SecurityAccessDeniedHandler::class.java)

    override fun handle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        accessDeniedException: AccessDeniedException
    ) {
        val authentication = SecurityContextHolder.getContext().authentication
        val username = authentication?.name ?: "anonymous"
        val authorities = authentication?.authorities?.joinToString(", ") ?: "none"
        val ip = ClientAddress.of(request)
        val userAgent = request.getHeader("User-Agent") ?: "unknown"
        val method = request.method
        val url = request.requestURL.toString() + (request.queryString?.let { "?$it" } ?: "")
        val sessionId = request.getSession(false)?.id ?: "no-session"

        logger.warn(
            "ACCESS DENIED | User: {} | IP: {} | Method: {} | URL: {} | Session: {} | Authorities: {} | User-Agent: {} | Reason: {}",
            username, ip, method, url, sessionId, authorities, userAgent, accessDeniedException.javaClass.simpleName
        )

        if (!response.isCommitted) {
            response.sendRedirect(target(request.servletPath.orEmpty(), sessionLost(accessDeniedException, authentication == null || authentication is AnonymousAuthenticationToken)))
        }
    }

    companion object {
        /** A missing or stale CSRF token, or nobody signed in: the session is gone, not the right. */
        fun sessionLost(exception: AccessDeniedException, anonymous: Boolean): Boolean = exception is CsrfException || anonymous

        fun target(path: String, sessionLost: Boolean): String = when {
            !sessionLost -> "/no-access"
            path == "/setup" || path.startsWith("/setup/") -> "/setup?sessionLost"
            else -> "/no-access?reason=session"
        }
    }
}
