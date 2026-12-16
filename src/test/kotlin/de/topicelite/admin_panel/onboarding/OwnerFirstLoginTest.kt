package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.driver.handler.OAuth2LoginSuccessHandler
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mariadb.MariaDBContainer
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The first login of an owner on a fresh panel, through the real login handler and database: it lands
 * on the guide, sees the owner-only step, and after "Führung ausblenden" lands on the dashboard. Runs
 * in order on one database, because the first login is only the first once.
 */
@SpringBootTest(
    classes = [AdminPanelApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = [
        "panel.base-url=http://localhost:8080",
        // 32 zero bytes, Base64 — test key only
        "panel.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "panel.data-dir=build/tmp/owner-first-login-test",
        "panel.owners=${OwnerFirstLoginTest.OWNER_ID}",
        "logging.file.name=",
    ],
)
@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class OwnerFirstLoginTest {

    @Autowired
    lateinit var webContext: WebApplicationContext

    @Autowired
    lateinit var loginHandler: OAuth2LoginSuccessHandler

    @Autowired
    lateinit var guide: SetupGuide

    @Test
    @Order(1)
    fun `on a fresh panel the owner lands on the guide`() {
        assertEquals(0, guide.progress().entries.count { it.state.settled }, "a fresh panel has nothing set up")
        assertEquals(SetupGuide.PATH, login(OWNER_ID))
    }

    @Test
    @Order(2)
    fun `the owner sees every step and may set up the team`() {
        val owner = token(OWNER_ID)
        val overview = html(get(SetupGuide.PATH), owner)
        // no language in the profile: the system language, English by default
        listOf("Appearance", "Choose modules", "Discord bot", "FiveM servers", "Team and admins").forEach {
            assertContains(overview, it)
        }
        val team = html(get("${SetupGuide.PATH}/team"), owner)
        assertFalse(team.contains("Only owners set up this step"), "the owner is not locked out of the team step")

        assertContains(html(get("/dashboard"), owner), "id=\"guideCardTitle\"")
    }

    @Test
    @Order(3)
    fun `after hiding the guide the owner lands on the dashboard`() {
        val response = perform(post("${SetupGuide.PATH}/hide"), token(OWNER_ID))
        assertEquals(302, response.status)
        try {
            assertEquals("/dashboard", login(OWNER_ID))
            assertFalse(html(get("/dashboard"), token(OWNER_ID)).contains("id=\"guideCardTitle\""), "no card while hidden")
        } finally {
            perform(post("${SetupGuide.PATH}/show"), token(OWNER_ID))
        }
    }

    private fun login(discordId: Long): String {
        val response = MockHttpServletResponse()
        loginHandler.onAuthenticationSuccess(MockHttpServletRequest(), response, token(discordId))
        return response.redirectedUrl!!
    }

    private fun token(discordId: Long): OAuth2AuthenticationToken {
        val principal = DefaultOAuth2User(
            listOf(SimpleGrantedAuthority("ROLE_USER")),
            mapOf("id" to "$discordId", "username" to "owner"),
            "id",
        )
        return OAuth2AuthenticationToken(principal, principal.authorities, "discord")
    }

    private fun html(request: AbstractMockHttpServletRequestBuilder<*>, user: OAuth2AuthenticationToken): String {
        val response = perform(request, user)
        assertEquals(200, response.status, response.redirectedUrl ?: response.errorMessage ?: "")
        return response.contentAsString
    }

    private fun perform(request: AbstractMockHttpServletRequestBuilder<*>, user: OAuth2AuthenticationToken): MockHttpServletResponse =
        MockMvcBuilders.webAppContextSetup(webContext).build()
            .perform(request.principal(user).requestAttr("_csrf", DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token")))
            .andReturn().response

    companion object {
        const val OWNER_ID = 399000000000000001L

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
