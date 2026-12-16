package de.topicelite.admin_panel.security

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.web.filter.OncePerRequestFilter
import java.security.SecureRandom
import java.util.Base64

/**
 * Content Security Policy and Permissions-Policy for the browser chain (`docs/security.md`).
 *
 * Scripts run only from the panel's own files or from `<script>` blocks that carry the nonce of this
 * request; inline event handlers (`onclick="…"`) and `javascript:` URLs are blocked. Every `<script>`
 * block in the templates carries `th:nonce="${cspNonce}"` (the request attribute [NONCE_ATTRIBUTE]);
 * pages bind their buttons through `data-action` and `static/js/actions.js`. `TemplateSecurityTest`
 * keeps both rules. X-Frame-Options, Referrer-Policy, nosniff and HSTS are written by Spring Security
 * (`SecurityConfig`).
 */
class SecurityHeadersFilter : OncePerRequestFilter() {

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val nonce = newNonce()
        request.setAttribute(NONCE_ATTRIBUTE, nonce)
        response.setHeader("Content-Security-Policy", policy(nonce))
        response.setHeader("Permissions-Policy", PERMISSIONS_POLICY)
        chain.doFilter(request, response)
    }

    companion object {
        /** Request attribute (and Thymeleaf variable) with the nonce of the current request. */
        const val NONCE_ATTRIBUTE = "cspNonce"

        private val random = SecureRandom()

        private val DIRECTIVES = listOf(
            "default-src 'self'",
            // 3000+ style attributes in the templates; styles cannot run script
            "style-src 'self' 'unsafe-inline'",
            // Avatars, item and coin-shop images, embed previews come from any host the team enters
            "img-src * data: blob:",
            "media-src * data: blob:",
            "font-src 'self' data:",
            "connect-src 'self'",
            "worker-src 'self' blob:",
            "object-src 'none'",
            "base-uri 'self'",
            "frame-src 'none'",
            "frame-ancestors 'none'",
        )

        const val PERMISSIONS_POLICY =
            "camera=(), microphone=(), geolocation=(), payment=(), usb=(), serial=(), bluetooth=(), " +
                "magnetometer=(), gyroscope=(), accelerometer=()"

        fun policy(nonce: String): String = (DIRECTIVES + "script-src 'self' 'nonce-$nonce'").joinToString("; ")

        private const val NONCE_BYTES = 16

        fun newNonce(): String = ByteArray(NONCE_BYTES).also(random::nextBytes).let(Base64.getEncoder()::encodeToString)
    }
}
