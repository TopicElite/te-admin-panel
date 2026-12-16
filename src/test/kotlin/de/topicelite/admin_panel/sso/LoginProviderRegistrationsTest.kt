package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.settings.SecretCipher
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.ClientAuthenticationMethod
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Registrations built from `login_provider` rows, with a discovery document handed in instead of fetched. */
class LoginProviderRegistrationsTest {

    private val repository: LoginProviderRepository = mock(LoginProviderRepository::class.java)
    private val cipher = SecretCipher.fromBase64(TEST_KEY)
    private val fetched = mutableListOf<String>()
    private var document: Map<String, Any> = discoveryDocument(ISSUER)
    private val discovery = OidcDiscovery { location -> fetched += location; document }
    private val mainConfig = MainConfig().apply { domain = "https://panel.example.com/" }
    private val registrations = LoginProviderRegistrations(repository, cipher, discovery, mainConfig)

    private fun oidc(secret: String? = "s3cret", pkce: Boolean = true, enabled: Boolean = true, discoveryUri: String? = null) = LoginProvider(
        registrationId = "keycloak", name = "Keycloak", kind = LoginProviderKind.OIDC, enabled = enabled,
        clientId = "te-panel", clientSecretCipher = secret?.let(cipher::encrypt), issuerUri = ISSUER, discoveryUri = discoveryUri,
        scopes = "openid profile email groups", pkce = pkce, id = 1,
    ).also { `when`(repository.findByRegistrationId("keycloak")).thenReturn(it) }

    @Test
    fun `OIDC registration comes from the discovery document`() {
        oidc()
        val registration = assertNotNull(registrations.registration(RegistrationId("keycloak")))

        assertEquals(listOf("$ISSUER/.well-known/openid-configuration"), fetched)
        assertEquals("$ISSUER/protocol/openid-connect/auth", registration.providerDetails.authorizationUri)
        assertEquals("http://keycloak:8080/realms/te/protocol/openid-connect/token", registration.providerDetails.tokenUri)
        assertEquals("http://keycloak:8080/realms/te/protocol/openid-connect/certs", registration.providerDetails.jwkSetUri)
        assertEquals(ISSUER, registration.providerDetails.issuerUri)
        assertEquals("sub", registration.providerDetails.userInfoEndpoint.userNameAttributeName)
        assertEquals(setOf("openid", "profile", "email", "groups"), registration.scopes)
        assertEquals("s3cret", registration.clientSecret)
        assertEquals(ClientAuthenticationMethod.CLIENT_SECRET_BASIC, registration.clientAuthenticationMethod)
        assertEquals(AuthorizationGrantType.AUTHORIZATION_CODE, registration.authorizationGrantType)
        assertTrue(registration.clientSettings.isRequireProofKey)
        assertEquals("Keycloak", registration.clientName)
    }

    @Test
    fun `redirect URI comes from panel base-url, not from the request`() {
        oidc()
        assertEquals("https://panel.example.com/login/oauth2/code/{registrationId}", registrations.registration(RegistrationId("keycloak"))!!.redirectUri)
        assertEquals("https://panel.example.com/login/oauth2/code/keycloak", registrations.redirectUriOf("keycloak"))
    }

    @Test
    fun `an own discovery address is read instead of the issuer's`() {
        oidc(discoveryUri = "http://keycloak:8080/realms/te/.well-known/openid-configuration")
        assertNotNull(registrations.registration(RegistrationId("keycloak")))
        assertEquals(listOf("http://keycloak:8080/realms/te/.well-known/openid-configuration"), fetched)
    }

    @Test
    fun `a document naming another issuer is refused`() {
        val provider = oidc()
        document = discoveryDocument("https://evil.example.com/realms/te")

        assertNull(registrations.registration(RegistrationId("keycloak")))
        assertContains(TestMessages.german(registrations.state(provider).error!!), "evil.example.com")
        assertTrue(registrations.buttons().isEmpty())
    }

    @Test
    fun `a failure is kept instead of fetched on every page, a change clears it`() {
        val provider = oidc()
        document = discoveryDocument("https://evil.example.com")
        registrations.state(provider)
        registrations.state(provider)
        assertEquals(1, fetched.size)

        document = discoveryDocument(ISSUER)
        registrations.onChanged(LoginProviderChangedEvent(RegistrationId("keycloak")))
        assertNull(registrations.state(provider).error)
    }

    @Test
    fun `without secret the client is public and always uses PKCE`() {
        oidc(secret = null, pkce = false)
        val registration = registrations.registration(RegistrationId("keycloak"))!!
        assertEquals(ClientAuthenticationMethod.NONE, registration.clientAuthenticationMethod)
    }

    @Test
    fun `unknown and disabled providers are not found`() {
        oidc(enabled = false)
        assertNull(registrations.registration(RegistrationId("keycloak")))
        assertNull(registrations.registration(RegistrationId("nobody")))
        assertTrue(fetched.isEmpty(), "a disabled provider is not even asked")
    }

    @Test
    fun `OAuth2 uses the three addresses and the top-level key of the ID field`() {
        val provider = LoginProvider(
            registrationId = "twitch", name = "Twitch", kind = LoginProviderKind.OAUTH2, clientId = "abc",
            clientSecretCipher = cipher.encrypt("x"),
            authorizationUri = "https://id.twitch.tv/oauth2/authorize", tokenUri = "https://id.twitch.tv/oauth2/token",
            userInfoUri = "https://api.twitch.tv/helix/users", subjectClaim = "data.0.id", scopes = "", id = 2,
        )
        `when`(repository.findByRegistrationId("twitch")).thenReturn(provider)
        val registration = registrations.registration(RegistrationId("twitch"))!!

        assertEquals("data", registration.providerDetails.userInfoEndpoint.userNameAttributeName)
        assertEquals(ClientAuthenticationMethod.CLIENT_SECRET_POST, registration.clientAuthenticationMethod)
        assertEquals("https://api.twitch.tv/helix/users", registration.providerDetails.userInfoEndpoint.uri)
        assertTrue(fetched.isEmpty())
    }

    @Test
    fun `a secret that cannot be decrypted makes the provider unusable, not the login page`() {
        val provider = oidc()
        provider.clientSecretCipher = SecretCipher.fromBase64("AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=").encrypt("other key")
        assertContains(TestMessages.german(registrations.state(provider).error!!), "panel.secret-key")
    }

    @Test
    fun `the authorization request carries state, nonce and PKCE`() {
        oidc()
        val repository = ClientRegistrationRepository { id -> if (id == "keycloak") registrations.registration(RegistrationId(id)) else null }
        val request = MockHttpServletRequest("GET", "/oauth2/authorization/keycloak").apply { servletPath = "/oauth2/authorization/keycloak" }

        val resolved = assertNotNull(DiscordLinkAuthorizationRequestResolver(repository).resolve(request))
        val uri = resolved.authorizationRequestUri
        listOf("state=", "nonce=", "code_challenge=", "code_challenge_method=S256", "redirect_uri=", "panel.example.com")
            .forEach { assertContains(uri, it) }
        assertFalse(uri.contains("client_secret"))
    }

    companion object {
        const val ISSUER = "http://localhost:8180/realms/te"
        private const val TEST_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="

        /** A Keycloak-like document reached over the Docker network: browser endpoints on the issuer, the rest internal. */
        fun discoveryDocument(issuer: String): Map<String, Any> = mapOf(
            "issuer" to issuer,
            "authorization_endpoint" to "$ISSUER/protocol/openid-connect/auth",
            "token_endpoint" to "http://keycloak:8080/realms/te/protocol/openid-connect/token",
            "userinfo_endpoint" to "http://keycloak:8080/realms/te/protocol/openid-connect/userinfo",
            "jwks_uri" to "http://keycloak:8080/realms/te/protocol/openid-connect/certs",
            "response_types_supported" to listOf("code"),
            "subject_types_supported" to listOf("public"),
            "id_token_signing_alg_values_supported" to listOf("RS256"),
            "grant_types_supported" to listOf("authorization_code"),
            "token_endpoint_auth_methods_supported" to listOf("client_secret_basic", "client_secret_post"),
            "code_challenge_methods_supported" to listOf("S256"),
        )
    }
}
