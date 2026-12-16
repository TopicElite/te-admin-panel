package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.setup.SettingsClientRegistrationRepository
import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames

/**
 * Spring Security's resolver (state, nonce, PKCE), with one change: while a [PendingLink] waits in the
 * session, the Discord login only asks for `identify` — linking needs the Discord ID and nothing else.
 * Same registration and redirect URI as the normal Discord login, so the Discord application needs no
 * second redirect.
 */
class DiscordLinkAuthorizationRequestResolver(registrations: ClientRegistrationRepository) : OAuth2AuthorizationRequestResolver {

    private val delegate = DefaultOAuth2AuthorizationRequestResolver(
        registrations, OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI,
    )

    override fun resolve(request: HttpServletRequest): OAuth2AuthorizationRequest? = narrow(request, delegate.resolve(request))

    override fun resolve(request: HttpServletRequest, clientRegistrationId: String): OAuth2AuthorizationRequest? =
        narrow(request, delegate.resolve(request, clientRegistrationId))

    private fun narrow(request: HttpServletRequest, resolved: OAuth2AuthorizationRequest?): OAuth2AuthorizationRequest? {
        if (resolved == null) return null
        val registrationId = resolved.getAttribute<String>(OAuth2ParameterNames.REGISTRATION_ID)
        if (registrationId != SettingsClientRegistrationRepository.DISCORD || PendingLink.of(request.getSession(false)) == null) return resolved
        return OAuth2AuthorizationRequest.from(resolved).scopes(LINK_SCOPES).build()
    }

    companion object {
        val LINK_SCOPES = setOf("identify")
    }
}
