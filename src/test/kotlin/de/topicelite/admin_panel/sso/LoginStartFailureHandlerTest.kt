package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.setup.SetupService
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Starting a login through a provider that cannot be used: Spring Security's own filter, with the panel's resolver
 * and failure handler as wired in the security configuration, sends the person back to the login page instead of
 * answering 500.
 */
class LoginStartFailureHandlerTest {

    private val providers: LoginProviderRepository = mock(LoginProviderRepository::class.java)
    private val setupService: SetupService = mock(SetupService::class.java)
    private val handler = LoginStartFailureHandler(providers, setupService)

    /** No registration can be built, like an OIDC provider whose discovery document is not reachable. */
    private val nothingBuilds = ClientRegistrationRepository { null }

    private fun start(id: String): MockHttpServletResponse {
        val filter = OAuth2AuthorizationRequestRedirectFilter(DiscordLinkAuthorizationRequestResolver(nothingBuilds))
        filter.setAuthenticationFailureHandler(handler)
        val request = MockHttpServletRequest("GET", "/oauth2/authorization/$id").apply { servletPath = "/oauth2/authorization/$id" }
        val response = MockHttpServletResponse()
        filter.doFilter(request, response, MockFilterChain())
        return response
    }

    private fun provider(enabled: Boolean) = LoginProvider(
        registrationId = "keycloak", name = "Keycloak", kind = LoginProviderKind.OIDC, enabled = enabled, clientId = "panel",
        issuerUri = "https://sso.example.org/realms/panel",
    )

    @Test
    fun `an enabled provider that cannot be built is unavailable for now`() {
        `when`(providers.findByRegistrationId("keycloak")).thenReturn(provider(enabled = true))
        val response = start("keycloak")
        assertEquals(302, response.status)
        assertEquals("/login?error=${LoginError.UNAVAILABLE.code}", response.redirectedUrl)
    }

    @Test
    fun `an unknown or switched-off provider is not set up`() {
        assertEquals("/login?error=${LoginError.PROVIDER.code}", start("unknown").redirectedUrl)
        `when`(providers.findByRegistrationId("keycloak")).thenReturn(provider(enabled = false))
        assertEquals("/login?error=${LoginError.PROVIDER.code}", start("keycloak").redirectedUrl)
        // Discord without a Discord application in the settings
        assertEquals("/login?error=${LoginError.PROVIDER.code}", start("discord").redirectedUrl)
    }

    @Test
    fun `the probe login of the setup goes back to the setup`() {
        `when`(setupService.hasGrant(any())).thenReturn(true)
        assertEquals("/setup?probeFailed", start("discord").redirectedUrl)
    }

    @Test
    fun `only an ID in its exact spelling is taken from the path`() {
        fun request(path: String) = MockHttpServletRequest("GET", path)
        assertEquals(RegistrationId("keycloak"), LoginStartFailureHandler.registrationIdOf(request("/oauth2/authorization/keycloak")))
        assertNull(LoginStartFailureHandler.registrationIdOf(request("/oauth2/authorization/Key%0Acloak")))
        assertNull(LoginStartFailureHandler.registrationIdOf(request("/login")))
    }
}
