package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.configs.PanelSessionCookieSerializer
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.SettingsService
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.env.Environment
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.stereotype.Controller
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ResponseBody
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mariadb.MariaDBContainer
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Locale
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Error pages speak the language of the signed-in user, like every other page (CR-008): system language German,
 * the user picked English in the profile. A real server with a real session, because only the servlet container
 * dispatches errors to `/error`. The panel runs in setup mode: the test routes live under `/setup/`, the user signs
 * in through a test route that stores the security context in the session like the login does.
 */
@SpringBootTest(
    classes = [AdminPanelApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "panel.base-url=http://localhost:8080",
        // 32 zero bytes, Base64 — test key only
        "panel.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "panel.data-dir=build/tmp/error-page-language-test",
        "panel.owners=${ErrorPageLanguageTest.USER_ID}",
        "logging.file.name=",
    ],
)
@Import(ErrorPageLanguageTest.Routes::class)
@Testcontainers(disabledWithoutDocker = true)
class ErrorPageLanguageTest {

    @Autowired
    lateinit var environment: Environment

    @Autowired
    lateinit var loginHandler: OAuth2LoginSuccessHandler

    @Autowired
    lateinit var users: UserRepository

    @Autowired
    lateinit var webUsers: WebUserRepository

    @Autowired
    lateinit var settings: SettingsService

    @Autowired
    lateinit var sessionCookies: PanelSessionCookieSerializer

    private val client: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()

    @BeforeEach
    fun englishUserOnAGermanPanel() {
        if (users.findByDiscordIdLong(USER_ID).isEmpty) {
            // The real login creates the user rows (the user is an owner, so no Discord role is needed)
            loginHandler.onAuthenticationSuccess(MockHttpServletRequest(), MockHttpServletResponse(), token())
            SecurityContextHolder.clearContext()
        }
        val user = users.findByDiscordIdLong(USER_ID).orElseThrow()
        webUsers.updateLanguage(webUsers.findByUser(user).orElseThrow().id!!, "en")
        settings.update(LanguageSettings.DEFAULT_LANGUAGE, "de", "test")
    }

    @Test
    fun `a normal page of the signed-in user is English`() {
        val session = signIn()
        assertEquals("en", browser("/setup/locale-test/page", session).body())
    }

    @Test
    fun `the session cookie has the generated name of this installation`() {
        signIn()
        assertTrue(Regex("TE_SESSION_[0-9a-f]{8}").matches(sessionCookies.name()), sessionCookies.name())
    }

    @Test
    fun `a session from before the update still signs in through the old SESSION cookie`() {
        val legacy = "SESSION=" + signIn().substringAfter('=')
        assertEquals("en", browser("/setup/locale-test/page", legacy).body())
    }

    @Test
    fun `404 of the signed-in user is English`() {
        assertLanguage(browser("/setup/locale-test/missing", signIn()), 404, "en")
    }

    @Test
    fun `404 from sendError (switched-off module) of the signed-in user is English`() {
        assertLanguage(browser("/setup/locale-test/send-404", signIn()), 404, "en")
    }

    @Test
    fun `403 of the signed-in user is English`() {
        assertLanguage(browser("/setup/locale-test/forbidden", signIn()), 403, "en")
    }

    @Test
    fun `500 with an error ID of the signed-in user is English`() {
        val response = browser("/setup/locale-test/boom", signIn())
        assertLanguage(response, 500, "en")
        assertContains(response.body(), Regex("Error ID: [A-Z2-9]{8}"))
    }

    @Test
    fun `without a login the error page is in the system language`() {
        assertLanguage(browser("/setup/locale-test/missing", null), 404, "de")
        assertLanguage(browser("/setup/locale-test/boom", null), 500, "de")
    }

    private fun assertLanguage(response: HttpResponse<String>, status: Int, language: String) {
        assertEquals(status, response.statusCode())
        assertContains(response.body(), "data-panel-error")
        assertContains(response.body(), Regex("<html[^>]*\\blang=\"$language\""), "error page $status in '$language'")
    }

    /** Signs in through the test route and returns the session cookie. */
    private fun signIn(): String {
        val response = browser("/setup/locale-test/sign-in", null)
        assertEquals(200, response.statusCode())
        val cookie = response.headers().allValues("Set-Cookie").firstOrNull { it.startsWith(sessionCookies.name() + "=") }
        return assertNotNull(cookie, "the sign-in route opens a session").substringBefore(';')
    }

    private fun browser(path: String, session: String?): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI("http://localhost:${environment.getProperty("local.server.port")}$path"))
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "de-DE,de;q=0.9")
        session?.let { request.header("Cookie", it) }
        return client.send(request.GET().build(), HttpResponse.BodyHandlers.ofString())
    }

    @TestConfiguration
    class Routes {
        @Bean
        fun localeTestController() = LocaleTestController()
    }

    @Controller
    class LocaleTestController {
        /** Stores a signed-in context in the session, as `OAuth2LoginSuccessHandler` does after the login. */
        @GetMapping("/setup/locale-test/sign-in")
        @ResponseBody
        fun signIn(request: HttpServletRequest, response: HttpServletResponse): String {
            val context = SecurityContextHolder.createEmptyContext().apply { authentication = token() }
            HttpSessionSecurityContextRepository().saveContext(context, request, response)
            return "ok"
        }

        @GetMapping("/setup/locale-test/page")
        @ResponseBody
        fun page(locale: Locale): String = locale.language

        @GetMapping("/setup/locale-test/send-404")
        fun send404(response: HttpServletResponse) = response.sendError(HttpServletResponse.SC_NOT_FOUND)

        @GetMapping("/setup/locale-test/forbidden")
        fun forbidden(response: HttpServletResponse) = response.sendError(HttpServletResponse.SC_FORBIDDEN)

        @GetMapping("/setup/locale-test/boom")
        fun boom(): String = throw IllegalStateException("failure for the language test")
    }

    companion object {
        const val USER_ID = 399000000000000002L

        fun token(): OAuth2AuthenticationToken {
            val principal = DefaultOAuth2User(
                listOf(SimpleGrantedAuthority("ROLE_USER")),
                mapOf("id" to "$USER_ID", "username" to "english-owner"),
                "id",
            )
            return OAuth2AuthenticationToken(principal, principal.authorities, "discord")
        }

        private val db = MariaDBContainer("mariadb:10.6")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            if (!db.isRunning) db.start()
            registry.add("spring.datasource.url", db::getJdbcUrl)
            registry.add("spring.datasource.username", db::getUsername)
            registry.add("spring.datasource.password", db::getPassword)
        }
    }
}
