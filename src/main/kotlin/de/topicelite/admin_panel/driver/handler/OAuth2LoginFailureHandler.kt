package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.setup.SetupService
import de.topicelite.admin_panel.sso.LoginError
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.core.AuthenticationException
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.web.authentication.AuthenticationFailureHandler
import org.springframework.stereotype.Component

/**
 * After every failed login (Discord and every further provider): logs the reason as WARN, because the
 * user only sees a fixed sentence. A failed probe login of the setup goes back to the setup, any other to
 * the login page. A login whose start is no longer known (session gone, started in another window) gets
 * its own hint instead of the general one; nothing from the callback reaches the page.
 */
@Component
class OAuth2LoginFailureHandler(private val setupService: SetupService) : AuthenticationFailureHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun onAuthenticationFailure(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AuthenticationException,
    ) {
        // The wording is quoted in the public troubleshooting (docs/owner-and-permissions.md): keep it
        log.warn("Discord login failed: {}", reason(exception))
        response.sendRedirect(target(exception, inSetup = setupService.hasGrant(request.getSession(false))))
    }

    companion object {
        /**
         * Error codes of Spring Security for a callback whose authorization request is gone or does not
         * match: the session expired or was rebuilt, or the login was started again in another window.
         */
        private val EXPIRED_CODES = setOf("authorization_request_not_found", "invalid_state_parameter")

        /** Where a failed login goes: only fixed paths, nothing taken over from [exception]. */
        internal fun target(exception: AuthenticationException, inSetup: Boolean): String {
            val expired = (exception as? OAuth2AuthenticationException)?.error?.errorCode in EXPIRED_CODES
            return when {
                inSetup && expired -> "/setup?probeExpired"
                inSetup -> "/setup?probeFailed"
                expired -> "/login?error=${LoginError.EXPIRED.code}"
                else -> "/login?error=true"
            }
        }

        private const val MAX_LENGTH = 300
        private val ERROR_CODE = Regex("[A-Za-z0-9_.-]{1,64}")
        private val CONTROL_CHARACTERS = Regex("\\p{Cntrl}+")
        private val AUTHORIZATION = Regex("(?i)\\b(bearer|basic)\\s+\\S+")
        private val SECRET_VALUE = Regex(
            "(?i)(?<!/)\\b((?<!error )code|state|\\w*token|\\w*secret|code_verifier)\\b(\"?\\s*[=:]\\s*)(\"[^\"]*\"|[^\\s&,;}\\]]+)"
        )

        /**
         * Error code and description of [exception] as one line. Both may come from the query string
         * of the callback, i.e. from anybody: control characters, secret values and overlength are removed.
         */
        internal fun reason(exception: AuthenticationException): String {
            val error = (exception as? OAuth2AuthenticationException)?.error
                ?: return "${exception.javaClass.simpleName}: ${clean(exception.message)}"
            val code = error.errorCode.takeIf { ERROR_CODE.matches(it) } ?: "invalid error code"
            return "[$code] ${clean(error.description)}"
        }

        private fun clean(text: String?): String {
            if (text.isNullOrBlank()) return "no description"
            return text.replace(CONTROL_CHARACTERS, " ")
                .replace(AUTHORIZATION, "$1 ***")
                .replace(SECRET_VALUE, "$1$2***")
                .take(MAX_LENGTH)
        }
    }
}
