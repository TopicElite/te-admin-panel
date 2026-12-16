package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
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
import kotlin.test.assertTrue

/**
 * The pages of the login providers render with the real templates: login page with a button per provider,
 * the link page, the list on the tab "Anmeldung" and the provider page — and the audit log tab with rights
 * changes made through the real routes. Same context as
 * `SetupGuidePagesTest` (same properties and spy beans), so no second application starts.
 */
@SpringBootTest(
    classes = [AdminPanelApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = [
        "panel.base-url=http://localhost:8080",
        // the login page is in the system language; these assertions are German
        "PANEL_SETTING_GENERAL_LANGUAGE=de",
        // 32 zero bytes, Base64 — test key only
        "panel.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "panel.data-dir=build/tmp/guide-test",
        "logging.file.name=",
    ],
)
@Testcontainers(disabledWithoutDocker = true)
class LoginProviderPagesTest {

    @Autowired lateinit var webContext: WebApplicationContext
    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var webUserRepository: WebUserRepository
    @Autowired lateinit var providers: LoginProviderRepository
    @Autowired lateinit var identities: UserLoginIdentityRepository
    @Autowired lateinit var toolGroups: ToolPermissionGroupRepository

    @MockitoSpyBean lateinit var bindingForm: DiscordBindingForm
    @MockitoSpyBean lateinit var gateway: DiscordGateway

    @AfterEach
    fun cleanUp() {
        identities.deleteAll()
        providers.deleteAll()
    }

    private fun github(enabled: Boolean = true) = providers.save(
        LoginProvider(
            registrationId = "github", name = "GitHub", kind = LoginProviderKind.OAUTH2, enabled = enabled, clientId = "gh-client",
            authorizationUri = "https://github.com/login/oauth/authorize", tokenUri = "https://github.com/login/oauth/access_token",
            userInfoUri = "https://api.github.com/user", subjectClaim = "id", nameClaim = "login", scopes = "read:user",
        )
    )

    @Test
    fun `the login page has a button per working provider`() {
        github()
        val html = page(get("/login"))
        assertContains(html, "/oauth2/authorization/discord")
        assertContains(html, """href="/oauth2/authorization/github"""")
        assertContains(html, "Mit GitHub anmelden")
    }

    @Test
    fun `a switched-off provider has no button, known errors have their sentence`() {
        github(enabled = false)
        val html = page(get("/login").param("error", LoginError.DISCORD_TAKEN.code))
        assertFalse(html.contains("/oauth2/authorization/github"))
        assertContains(html, "schon mit einem anderen Konto bei diesem Anbieter verknüpft")
        assertContains(page(get("/login").param("error", "true")), "Login fehlgeschlagen")
        assertContains(page(get("/login").param("error", LoginError.EXPIRED.code)), "in einem anderen Fenster begonnen")
        assertContains(page(get("/login").param("error", LoginError.UNAVAILABLE.code)), "gerade nicht erreichbar")
    }

    @Test
    fun `the link page needs a waiting link`() {
        val pending = PendingLink(RegistrationId("github"), "GitHub", "42", "octocat", arrayListOf())
        val html = page(get("/login/link").sessionAttr(PendingLink.SESSION_ATTRIBUTE, pending))
        assertContains(html, "Mit Discord verknüpfen")
        assertContains(html, "octocat")

        assertEquals("/login?error=link-expired", perform(get("/login/link")).redirectedUrl)
    }

    @Test
    fun `admins see the providers on the login tab and their page read-only`() {
        github()
        val admin = admin(401L)
        val tab = page(get("/settings/login"), admin)
        assertContains(tab, "Weitere Login-Anbieter (SSO)")
        assertContains(tab, """href="/settings/login/providers/github"""")
        assertFalse(tab.contains("Anbieter anlegen"), "only owners create providers")

        val detail = page(get("/settings/login/providers/github"), admin)
        assertContains(detail, "Nur Owner ändern die Anmeldung.")
        assertContains(detail, "http://localhost:8080/login/oauth2/code/github")
        assertContains(detail, "Verknüpfte Konten")
        assertFalse(detail.contains("gh-client-secret"))

        assertContains(page(get("/settings/login/providers/new"), admin), "Login-Anbieter anlegen")
    }

    @Test
    fun `admins cannot create or delete providers`() {
        val admin = admin(402L)
        val response = perform(
            post("/settings/login/providers/new").param("name", "Evil").param("kind", "OIDC").param("clientId", "x")
                .param("issuerUri", "https://evil.example.com"),
            admin,
        )
        assertEquals("/settings/login", response.redirectedUrl)
        assertTrue(providers.findAll().isEmpty())

        github()
        perform(post("/settings/login/providers/github/delete").param("confirmName", "GitHub"), admin)
        assertTrue(providers.findByRegistrationId("github") != null)
    }

    @Test
    fun `rights changes land in the audit log, filtered by kind`() {
        val admin = admin(403L)
        val member = webUserRepository.save(
            WebUser(user = userRepository.save(User(username = "Mod", discordIdLong = 404L)), webUserActive = true)
        )
        perform(post("/admin/tool-groups").param("name", "Audit-Moderation"), admin)
        val group = toolGroups.findAll().single { it.name == "Audit-Moderation" }
        perform(post("/admin/tool-groups/${group.id}/save").param("name", "Audit-Moderation")
            .param("canWarn", "on").param("canTempBan", "on"), admin)
        perform(post("/webuser/${member.id}/edit/tool-group").param("groupId", "${group.id}"), admin)

        val rights = page(get("/settings/log").param("kind", "RIGHTS"), admin)
        assertContains(rights, "Tool-Gruppe Audit-Moderation: Rechte")
        assertContains(rights, "Temporär bannen, Verwarnen")
        assertContains(rights, "Mitglied Mod: Tool-Gruppe")
        assertContains(rights, "tool-group:${group.id}")
        assertContains(rights, "Admin (403)")
        assertContains(rights, """value="RIGHTS" selected="selected"""")

        val modules = page(get("/settings/log").param("kind", "MODULE"), admin)
        assertFalse(modules.contains("tool-group:${group.id}"), "the filter shows only the chosen kind")
        assertContains(page(get("/settings/log"), admin), "member:404:tool-group")
    }

    private fun page(request: AbstractMockHttpServletRequestBuilder<*>, user: OAuth2AuthenticationToken? = null): String {
        val response = perform(request, user)
        assertEquals(200, response.status, response.redirectedUrl ?: response.errorMessage ?: "")
        return response.contentAsString
    }

    private fun admin(discordId: Long): OAuth2AuthenticationToken {
        val user = userRepository.save(User(username = "Admin", discordIdLong = discordId))
        webUserRepository.save(WebUser(user = user, administratorGranted = true, webUserActive = true))
        val principal = DefaultOAuth2User(listOf(SimpleGrantedAuthority("ROLE_USER")), mapOf("id" to "$discordId"), "id")
        return OAuth2AuthenticationToken(principal, principal.authorities, "discord")
    }

    private fun perform(request: AbstractMockHttpServletRequestBuilder<*>, user: OAuth2AuthenticationToken? = null): MockHttpServletResponse {
        val withUser = if (user != null) request.principal(user) else request
        return MockMvcBuilders.webAppContextSetup(webContext).build()
            .perform(withUser.requestAttr("_csrf", DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token")))
            .andReturn().response
    }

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
