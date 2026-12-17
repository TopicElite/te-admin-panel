package de.topicelite.admin_panel.security

import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import jakarta.servlet.Filter
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextImpl
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.RequestPostProcessor
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mariadb.MariaDBContainer
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The security filters through the real chain (`docs/security.md`): security headers on pages, the CSP nonce in
 * the rendered `<script>` blocks, HSTS only on HTTPS, and the login rate limit. Same context as
 * `LoginProviderPagesTest` (properties and spy beans), plus Spring Security and the rate-limit filter in MockMvc.
 */
@SpringBootTest(
    classes = [AdminPanelApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = [
        "panel.base-url=http://localhost:8080",
        // 32 zero bytes, Base64 — test key only
        "panel.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "panel.data-dir=build/tmp/guide-test",
        "logging.file.name=",
    ],
)
@Testcontainers(disabledWithoutDocker = true)
class SecurityHeadersTest {

    @Autowired lateinit var webContext: WebApplicationContext
    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var webUserRepository: WebUserRepository

    @MockitoSpyBean lateinit var bindingForm: DiscordBindingForm
    @MockitoSpyBean lateinit var gateway: DiscordGateway

    @Test
    fun `pages carry the security headers`() {
        val response = perform(get("/login"))
        assertEquals(200, response.status)
        assertEquals("DENY", response.getHeader("X-Frame-Options"))
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"))
        assertEquals("strict-origin-when-cross-origin", response.getHeader("Referrer-Policy"))
        assertContains(response.getHeader("Permissions-Policy")!!, "camera=()")

        val csp = response.getHeader("Content-Security-Policy")!!
        listOf("frame-ancestors 'none'", "object-src 'none'", "base-uri 'self'", "default-src 'self'", "connect-src 'self'")
            .forEach { assertContains(csp, it) }
        val scriptSrc = csp.split(';').map(String::trim).single { it.startsWith("script-src ") }
        assertContains(scriptSrc, "'nonce-")
        assertFalse("'unsafe-inline'" in scriptSrc, "scripts only from files and nonce blocks")
        assertFalse("http" in scriptSrc, "no external script origin")
        assertNull(response.getHeader("Content-Security-Policy-Report-Only"))
    }

    @Test
    fun `HSTS only on HTTPS`() {
        assertNull(perform(get("/login")).getHeader("Strict-Transport-Security"))
        val secure = perform(get("/login").secure(true)).getHeader("Strict-Transport-Security")
        assertNotNull(secure)
        assertContains(secure, "max-age=31536000")
        assertFalse("includeSubDomains" in secure)
    }

    @Test
    fun `every script block on a page carries the nonce of its request`() {
        val first = perform(get("/settings/login"), admin(501L))
        assertEquals(200, first.status, first.redirectedUrl ?: "")
        val nonce = nonceOf(first)
        val html = first.contentAsString
        val inline = Regex("<script(?![^>]*\\bsrc=)[^>]*>").findAll(html).map { it.value }.toList()
        assertTrue(inline.isNotEmpty())
        assertEquals(emptyList(), inline.filterNot { "nonce=\"$nonce\"" in it })

        assertFalse(nonce == nonceOf(perform(get("/login"))), "the nonce is new per request")
    }

    @Test
    fun `too many logins from one address get 429`() {
        val address = RequestPostProcessor { it.remoteAddr = "203.0.113.77"; it }
        repeat(PublicRateLimits.LOGIN_PER_MINUTE) {
            assertFalse(rateLimited(get("/oauth2/authorization/discord").with(address)).status == 429)
        }
        val blocked = rateLimited(get("/login/oauth2/code/discord").with(address))
        assertEquals(429, blocked.status)
        assertNotNull(blocked.getHeader("Retry-After"))

        val other = RequestPostProcessor { it.remoteAddr = "203.0.113.78"; it }
        assertFalse(rateLimited(get("/oauth2/authorization/discord").with(other)).status == 429, "limits are per address")
    }

    private fun nonceOf(response: MockHttpServletResponse): String =
        Regex("'nonce-([^']+)'").find(response.getHeader("Content-Security-Policy")!!)!!.groupValues[1]

    private fun admin(discordId: Long): OAuth2AuthenticationToken {
        val user = userRepository.save(User(username = "Admin", discordIdLong = discordId))
        webUserRepository.save(WebUser(user = user, administratorGranted = true, webUserActive = true))
        val principal = DefaultOAuth2User(listOf(SimpleGrantedAuthority("ROLE_USER")), mapOf("id" to "$discordId"), "id")
        return OAuth2AuthenticationToken(principal, principal.authorities, "discord")
    }

    /** Through Spring Security, with [user] signed in via the session. */
    private fun perform(request: MockHttpServletRequestBuilder, user: OAuth2AuthenticationToken? = null): MockHttpServletResponse {
        val withUser = user?.let {
            request.sessionAttr(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, SecurityContextImpl(it))
        } ?: request
        return run(withUser, webContext.getBean("springSecurityFilterChain", Filter::class.java))
    }

    /** Only through the rate-limit filter (as registered by `PublicRateLimitFilterConfig`). */
    private fun rateLimited(request: MockHttpServletRequestBuilder): MockHttpServletResponse =
        run(request, webContext.getBean("publicRateLimitFilter", FilterRegistrationBean::class.java).filter as Filter)

    private fun run(request: MockHttpServletRequestBuilder, filter: Filter): MockHttpServletResponse =
        MockMvcBuilders.webAppContextSetup(webContext).addFilters<DefaultMockMvcBuilder>(filter).build()
            .perform(request).andReturn().response

    companion object {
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
