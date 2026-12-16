package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.setup.SetupService
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2Error
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Which page a failed login goes to: a login whose start is gone (session lost, other window) gets its
 * own hint, everything else the general one; the setup keeps its own pair. Nothing from the callback
 * reaches the address.
 */
class OAuth2LoginFailureTargetTest {

    private fun error(code: String, description: String? = null) =
        OAuth2AuthenticationException(OAuth2Error(code, description, null))

    private fun target(code: String, inSetup: Boolean = false) =
        OAuth2LoginFailureHandler.target(error(code), inSetup)

    @Test
    fun `a login whose start is gone is expired`() {
        assertEquals("/login?error=expired", target("authorization_request_not_found"))
        assertEquals("/login?error=expired", target("invalid_state_parameter"))
    }

    @Test
    fun `other errors keep the general message`() {
        listOf("access_denied", "invalid_token_response", "invalid_user_info_response", "client_registration_not_found")
            .forEach { assertEquals("/login?error=true", target(it), it) }
        assertEquals("/login?error=true", OAuth2LoginFailureHandler.target(BadCredentialsException("x"), inSetup = false))
    }

    @Test
    fun `the probe login of the setup has its own pair`() {
        assertEquals("/setup?probeExpired", target("authorization_request_not_found", inSetup = true))
        assertEquals("/setup?probeExpired", target("invalid_state_parameter", inSetup = true))
        assertEquals("/setup?probeFailed", target("access_denied", inSetup = true))
        assertEquals("/setup?probeFailed", OAuth2LoginFailureHandler.target(BadCredentialsException("x"), inSetup = true))
    }

    @Test
    fun `the description of the callback never reaches the address`() {
        val forged = error("authorization_request_not_found", "<script>x</script>&next=//evil")
        assertEquals("/login?error=expired", OAuth2LoginFailureHandler.target(forged, inSetup = false))
    }

    @Test
    fun `the handler redirects to the target`() {
        val setupService = mock(SetupService::class.java)
        val response = MockHttpServletResponse()
        OAuth2LoginFailureHandler(setupService)
            .onAuthenticationFailure(MockHttpServletRequest(), response, error("authorization_request_not_found"))
        assertEquals("/login?error=expired", response.redirectedUrl)

        `when`(setupService.hasGrant(any())).thenReturn(true)
        val inSetup = MockHttpServletResponse()
        OAuth2LoginFailureHandler(setupService)
            .onAuthenticationFailure(MockHttpServletRequest(), inSetup, error("authorization_request_not_found"))
        assertEquals("/setup?probeExpired", inSetup.redirectedUrl)
    }
}
