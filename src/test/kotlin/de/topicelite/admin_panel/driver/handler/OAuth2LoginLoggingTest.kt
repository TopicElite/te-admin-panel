package de.topicelite.admin_panel.driver.handler

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.onboarding.SetupGuide
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.setup.SetupService
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.core.AuthenticationException
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.savedrequest.RequestCache
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import de.topicelite.admin_panel.sso.SsoLoginService
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Every redirect to `/login?error=true` leaves its reason in the log, without code, token or secret.
 */
class OAuth2LoginLoggingTest {

    private val setupService = mock(SetupService::class.java)
    private val appender = ListAppender<ILoggingEvent>()
    private val loggers = listOf(OAuth2LoginFailureHandler::class.java, OAuth2LoginSuccessHandler::class.java)
        .map { LoggerFactory.getLogger(it) as Logger }

    @BeforeTest
    fun capture() {
        appender.start()
        loggers.forEach { it.addAppender(appender) }
    }

    @AfterTest
    fun release() {
        loggers.forEach { it.detachAppender(appender) }
    }

    private fun fail(exception: AuthenticationException): String? {
        val response = MockHttpServletResponse()
        OAuth2LoginFailureHandler(setupService).onAuthenticationFailure(MockHttpServletRequest(), response, exception)
        return response.redirectedUrl
    }

    private fun oauthError(code: String, description: String?) =
        OAuth2AuthenticationException(OAuth2Error(code, description, null))

    private fun warning(): String {
        val event = appender.list.single()
        assertEquals(Level.WARN, event.level)
        return event.formattedMessage
    }

    // ── failure handler ──────────────────────────────────────────────────────

    @Test
    fun `OAuth2 error code and description are logged`() {
        assertEquals("/login?error=true", fail(oauthError("invalid_token_response", "401 Unauthorized: [invalid_client]")))
        assertContains(warning(), "[invalid_token_response] 401 Unauthorized: [invalid_client]")
    }

    @Test
    fun `a failed probe login goes back to the setup and is logged too`() {
        `when`(setupService.hasGrant(any())).thenReturn(true)
        assertEquals("/setup?probeFailed", fail(oauthError("access_denied", null)))
        assertContains(warning(), "[access_denied]")
    }

    @Test
    fun `other exceptions are logged with their type`() {
        fail(BadCredentialsException("nope"))
        assertContains(warning(), "BadCredentialsException: nope")
    }

    @Test
    fun `code, token and secret never reach the log`() {
        fail(
            oauthError(
                "invalid_token_response",
                "code=AAA1&state=BBB2 client_secret: CCC3 {\"access_token\":\"DDD4\", \"refresh_token\" : \"EEE5\"} " +
                    "Authorization: Bearer FFF6 Basic GGG7 token=HHH8"
            )
        )
        val message = warning()
        listOf("AAA1", "BBB2", "CCC3", "DDD4", "EEE5", "FFF6", "GGG7", "HHH8").forEach {
            assertFalse(it in message, "$it in: $message")
        }
    }

    @Test
    fun `Discord's answer to a wrong client secret stays readable`() {
        val description = "401 Unauthorized on POST request for \"https://discord.com/api/oauth2/token\": " +
            "\"{\"error\": \"invalid_client\"}\""
        fail(oauthError("invalid_token_response", description))
        assertContains(warning(), description)
    }

    @Test
    fun `an error code inside the description stays readable`() {
        fail(oauthError("invalid_user_info_response", "Error details: [Error Code: insufficient_scope]"))
        assertContains(warning(), "Error Code: insufficient_scope")
    }

    @Test
    fun `text from the callback query cannot forge log lines or flood the log`() {
        fail(oauthError("x\r\nERROR forged", "a\r\nERROR forged " + "b".repeat(5000)))
        val message = warning()
        assertFalse('\n' in message || '\r' in message)
        assertContains(message, "invalid error code")
        assertTrue(message.length < 400, "length ${message.length}")
    }

    // ── success handler ──────────────────────────────────────────────────────

    @Suppress("UNCHECKED_CAST")
    private fun succeed(authentication: Authentication): String? {
        val response = MockHttpServletResponse()
        OAuth2LoginSuccessHandler(
            userService = mock(UserService::class.java),
            webUserService = mock(WebUserService::class.java),
            mainConfig = mock(MainConfig::class.java),
            requestCache = mock(RequestCache::class.java),
            discordUserService = mock(DiscordUserService::class.java),
            panelOwners = mock(PanelOwners::class.java),
            setupService = setupService,
            discordGateway = mock(DiscordGateway::class.java),
            setupGuide = mock(ObjectProvider::class.java) as ObjectProvider<SetupGuide>,
            ssoLogin = mock(SsoLoginService::class.java),
        ).onAuthenticationSuccess(MockHttpServletRequest(), response, authentication)
        return response.redirectedUrl
    }

    private fun discordUser(key: String, value: String) =
        OAuth2AuthenticationToken(DefaultOAuth2User(emptyList(), mapOf(key to value), key), emptyList(), "discord")

    @Test
    fun `unexpected authentication type is logged`() {
        assertEquals("/login?error=true", succeed(TestingAuthenticationToken("someone", "FFF6")))
        val message = warning()
        assertContains(message, "TestingAuthenticationToken")
        assertFalse("FFF6" in message)
    }

    @Test
    fun `user info without ID is logged`() {
        assertEquals("/login?error=true", succeed(discordUser("username", "someone")))
        assertContains(warning(), "no ID")
    }

    @Test
    fun `non-numeric ID is logged`() {
        assertEquals("/login?error=true", succeed(discordUser("id", "abc")))
        assertContains(warning(), "not a number")
    }

    @Test
    fun `an ID that is no account is refused like a non-numeric one`() {
        assertEquals("/login?error=true", succeed(discordUser("id", "0")))
        assertContains(warning(), "not an account id")
    }
}
