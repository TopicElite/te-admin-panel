package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.setup.SetupService
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.core.AuthenticationException
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter
import org.springframework.security.web.authentication.AuthenticationFailureHandler
import org.springframework.stereotype.Component

/**
 * When starting a login (`/oauth2/authorization/{id}`) fails before anything goes to the provider: the provider
 * is unknown, switched off, or cannot be built right now (discovery document not reachable). Spring Security
 * answers 500 by itself; this sends the person back to the login page with a sentence instead, and logs one
 * WARN line without a stack trace. A bookmark or a login page opened before the provider went down ends here.
 * A probe login of the setup goes back to the setup.
 */
@Component
class LoginStartFailureHandler(
    private val providers: LoginProviderRepository,
    private val setupService: SetupService,
) : AuthenticationFailureHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun onAuthenticationFailure(request: HttpServletRequest, response: HttpServletResponse, exception: AuthenticationException) {
        val id = registrationIdOf(request)
        val error = errorFor(id)
        val cause = exception.cause ?: exception
        log.warn("Login start through {} refused ({}): {}", id ?: "an invalid provider ID", error.code,
            cause.javaClass.simpleName + ": " + cause.message.orEmpty().replace(CONTROL_CHARACTERS, " ").take(MAX_REASON))
        val target = if (setupService.hasGrant(request.getSession(false))) "/setup?probeFailed" else "/login?error=${error.code}"
        response.sendRedirect(request.contextPath + target)
    }

    /** An enabled provider that cannot be built is down for now; anything else is not (or no longer) set up. */
    internal fun errorFor(id: RegistrationId?): LoginError =
        if (id != null && providers.findByRegistrationId(id.value)?.enabled == true) LoginError.UNAVAILABLE else LoginError.PROVIDER

    companion object {
        private const val MAX_REASON = 200
        private val CONTROL_CHARACTERS = Regex("\\p{Cntrl}+")
        private const val BASE = OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI + "/"

        /** The ID from the path, only in its exact spelling; anything else is `null` and never reaches the log. */
        internal fun registrationIdOf(request: HttpServletRequest): RegistrationId? {
            val path = request.requestURI.removePrefix(request.contextPath)
            return RegistrationId.orNull(path.takeIf { it.startsWith(BASE) }?.removePrefix(BASE))
        }
    }
}
