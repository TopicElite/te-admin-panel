package de.topicelite.admin_panel.setup

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.PanelMessageSource
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import de.topicelite.admin_panel.configs.MissingDatasourceUrlFailureAnalyzer
import de.topicelite.admin_panel.driver.controllers.SetupController
import de.topicelite.admin_panel.driver.handler.SecurityAccessDeniedHandler
import de.topicelite.admin_panel.driver.handler.SecurityAuthenticationEntryPoint
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.settings.LoginSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.BeanCreationException
import org.springframework.mock.env.MockEnvironment
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockHttpSession
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.ui.ExtendedModelMap
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Findings of the Windows test run: owners list, client address, setup form, start-up errors. */
class SetupHardeningTest {

    // ── panel.owners ─────────────────────────────────────────────────────────

    @Test
    fun `only an unset owner list allows the adoption`() {
        val env = MockEnvironment()
        val owners = PanelOwners(env)
        assertTrue(owners.unset())

        env.setProperty(PanelOwners.PROPERTY, "abc, -4")
        assertFalse(owners.unset())
        assertEquals(emptySet(), owners.configured())
        assertFalse(owners.adoptForSetup(DiscordId(222222222222222222L)), "a typo in panel.owners is no invitation")
        assertNull(owners.adoptedOwner())

        env.setProperty(PanelOwners.PROPERTY, " ")
        assertTrue(owners.adoptForSetup(DiscordId(222222222222222222L)))
        PanelOwners.install(null)
    }

    @Test
    fun `an owner list without a valid id is reported at start-up`() {
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val logger = LoggerFactory.getLogger(PanelOwners::class.java) as Logger
        logger.addAppender(appender)
        try {
            PanelOwners(MockEnvironment().withProperty(PanelOwners.PROPERTY, "abc"))
        } finally {
            logger.detachAppender(appender)
            PanelOwners.install(null)
        }
        val messages = appender.list.map { it.formattedMessage }
        assertTrue(messages.any { "invalid Discord ID 'abc'" in it }, messages.toString())
        assertTrue(messages.any { "contains no valid Discord ID" in it }, messages.toString())
    }

    // ── client address in the security handlers ──────────────────────────────

    @Test
    fun `security handlers log the real client address, not a forged header`() {
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val loggers = listOf(SecurityAccessDeniedHandler::class.java, SecurityAuthenticationEntryPoint::class.java)
            .map { LoggerFactory.getLogger(it) as Logger }
        loggers.forEach {
            it.level = ch.qos.logback.classic.Level.DEBUG
            it.addAppender(appender)
        }
        try {
            fun forged() = MockHttpServletRequest("GET", "/x").apply {
                remoteAddr = "203.0.113.7"
                addHeader("X-Forwarded-For", "192.0.2.66")
            }
            SecurityAccessDeniedHandler().handle(forged(), MockHttpServletResponse(), AccessDeniedException("no"))
            SecurityAuthenticationEntryPoint().commence(forged(), MockHttpServletResponse(), BadCredentialsException("no"))
        } finally {
            loggers.forEach {
                it.detachAppender(appender)
                it.level = null
            }
        }
        assertEquals(2, appender.list.size)
        appender.list.forEach {
            assertContains(it.formattedMessage, "203.0.113.7")
            assertFalse("192.0.2.66" in it.formattedMessage)
        }
    }

    // ── setup form ───────────────────────────────────────────────────────────

    private val setupService = mock(SetupService::class.java)
    private val settingsService = mock(SettingsService::class.java)
    private val controller = SetupController(
        setupService, settingsService, mock(SettingsClientRegistrationRepository::class.java), PanelOwners(MockEnvironment()),
        PanelMessages(PanelMessageSource()),
    )

    private val setupSession = MockHttpSession()

    private fun grantedRequest() = MockHttpServletRequest("POST", "/setup/discord").apply { setSession(setupSession) }

    @Test
    fun `a refused client id is shown again, the secret never`() {
        // Literal arguments: a matcher would hand null to the non-null Kotlin parameters
        `when`(setupService.isAvailable(setupSession)).thenReturn(true)
        `when`(setupService.saveDiscord(setupSession, "123", "very-secret")).thenReturn(UiMessage("setting.rule.snowflake"))
        val redirect = RedirectAttributesModelMap()

        controller.saveDiscord(" 123 ", "very-secret", grantedRequest(), redirect)

        assertEquals("123", redirect.flashAttributes[SetupController.TYPED_CLIENT_ID])
        assertFalse(redirect.flashAttributes.values.any { "very-secret" in it.toString() })

        `when`(setupService.hasGrant(setupSession)).thenReturn(true)
        `when`(setupService.dataDir()).thenReturn(java.nio.file.Paths.get("data"))
        `when`(settingsService.text(LoginSettings.DISCORD_CLIENT_ID)).thenReturn("999988887777666655")
        val model = ExtendedModelMap().addAttribute(SetupController.TYPED_CLIENT_ID, "123")
        controller.show(grantedRequest(), java.util.Locale.ENGLISH, model)
        assertEquals("123", model.getAttribute("clientId"))
        PanelOwners.install(null)
    }

    @Test
    fun `the client id message names the rule once`() {
        val failure = LoginSettings.DISCORD_CLIENT_ID.parse("123").exceptionOrNull()
        assertEquals("Discord: Client-ID: 15–22 Ziffern", TestMessages.germanProblem(failure))
    }

    // ── start-up without a JDBC URL ──────────────────────────────────────────

    @Test
    fun `missing datasource url gives a readable start-up error`() {
        val failure = BeanCreationException("dataSource", "Failed to determine a suitable driver class")
        val analysis = MissingDatasourceUrlFailureAnalyzer(MockEnvironment().withProperty("spring.datasource.url", "")).analyze(failure)
        assertNotNull(analysis)
        assertContains(analysis.description.orEmpty(), "spring.datasource.url is not set")
        assertContains(analysis.action.orEmpty(), "jdbc:postgresql://")

        val configured = MockEnvironment().withProperty("spring.datasource.url", "jdbc:mariadb://db:3306/panel")
        assertNull(MissingDatasourceUrlFailureAnalyzer(configured).analyze(failure))
        assertNull(MissingDatasourceUrlFailureAnalyzer(MockEnvironment()).analyze(IllegalStateException("other")))
    }
}
