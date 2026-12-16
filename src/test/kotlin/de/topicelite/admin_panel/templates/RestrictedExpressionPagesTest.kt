package de.topicelite.admin_panel.templates

import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.Changelog
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameschema.GameTestDatabases
import de.topicelite.admin_panel.gameserver.GameDataServers
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.gameserver.GameServerRepository
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.repositories.ChangelogRepository
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.SecretCipher
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mariadb.MariaDBContainer
import kotlin.test.assertContains
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals

/**
 * Renders the pages that once handed a bean call to Thymeleaf's restricted mode (fragment parameters, `th:utext`,
 * the `th:href` expression) with the real templates and the Thymeleaf version of the build, against the ESX mini
 * schema. Each of them answered 500 before; [RestrictedExpressionTemplateTest] keeps the pattern out of every
 * other template. Same properties and spy beans as the other page tests.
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
class RestrictedExpressionPagesTest {

    @Autowired lateinit var webContext: WebApplicationContext
    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var webUserRepository: WebUserRepository
    @Autowired lateinit var fiveMUserRepository: FiveMUserRepository
    @Autowired lateinit var serverRepository: GameServerRepository
    @Autowired lateinit var changelogRepository: ChangelogRepository
    @Autowired lateinit var primaryServer: PrimaryServer
    @Autowired lateinit var modules: ModuleService
    @Autowired lateinit var cipher: SecretCipher

    @MockitoSpyBean lateinit var bindingForm: DiscordBindingForm
    @MockitoSpyBean lateinit var gateway: DiscordGateway

    private lateinit var admin: OAuth2AuthenticationToken

    @BeforeEach
    fun setUp() {
        server(MAIN, primary = true)
        server(OTHER, primary = false)
        admin = admin(NEXT_DISCORD_ID.incrementAndGet())
    }

    @AfterEach
    fun cleanUp() {
        listOf(MAIN, OTHER).forEach { key -> serverRepository.findByKey(key.value)?.let(serverRepository::delete) }
        forgetServers()
        modules.setEnabled("phone-apps", false, "test")
        modules.setEnabled("grafana", false, "test")
    }

    @Test
    fun `character detail page renders`() {
        val html = page(get("/fivem/character/{id}/view", "char1:aaaa1111"))
        assertContains(html, "Adler")
        assertContains(html, "AB 123")
    }

    @Test
    fun `vehicle detail page renders`() {
        assertContains(page(get("/fivem/vehicle/{plate}/view", "AB 123")), "AB 123")
    }

    @Test
    fun `stash detail page renders`() {
        assertContains(page(get("/fivem/stash/view").param("name", "locker_1").param("owner", "char1:aaaa1111")), "locker_1")
    }

    @Test
    fun `on another server the banner carries the page it was opened on`() {
        val html = page(
            // currentPage reads the raw query string, which MockMvc only sets from the URL, not from param()
            get("/fivem/stash/view?name=locker_1&owner=char1:aaaa1111")
                .sessionAttr(GameDataServers.SESSION_ATTRIBUTE, OTHER.value),
        )
        assertContains(html, "name=\"back\" value=\"/fivem/stash/view?name=locker_1&amp;owner=")
    }

    @Test
    fun `phone page renders`() {
        modules.setEnabled("phone-apps", true, "test")
        assertContains(page(get("/fivem/character/{id}/phone", "char1:bbbb2222")), "Clara")
    }

    @Test
    fun `character page of a player file renders`() {
        val user = userRepository.save(User(username = "Spieler", discordIdLong = PLAYER_DISCORD_ID))
        fiveMUserRepository.save(FiveMUser(user = user, licenses1Ids = mutableSetOf("license:aaaa1111")))
        assertContains(page(get("/user/{id}/fivem-chars/1", PLAYER_DISCORD_ID)), "Adler")
    }

    @Test
    fun `changelog renders its markdown`() {
        val entry = changelogRepository.save(Changelog(title = "Render", version = "0.1.0", body = "**fett** und `code`"))
        try {
            val html = page(get("/changelog"))
            assertContains(html, "<strong>fett</strong>")
        } finally {
            changelogRepository.delete(entry)
        }
    }

    @Test
    fun `integration settings with a documentation link render`() {
        // the fields, and with them the documentation links, only show while the module is on
        modules.setEnabled("grafana", true, "test")
        assertContains(page(get("/settings/integrations/grafana")), "grafana.account-linking")
    }

    private fun server(key: ServerKey, primary: Boolean) {
        val db = GameTestDatabases.connection("esx")
        serverRepository.findByKey(key.value)?.let(serverRepository::delete)
        serverRepository.save(
            GameServer(
                key = key.value, name = "Render ${key.value}", primaryServer = primary, databaseHost = db.host,
                databasePort = db.port, databaseName = db.database, databaseUser = db.user,
                databasePasswordCipher = cipher.encrypt(db.password),
            ),
        )
        forgetServers()
    }

    /** Saving through the repository sends no event; the main server is held in memory until one comes. */
    private fun forgetServers() = primaryServer.onServerChanged(GameServerChangedEvent(0L, MAIN, false))

    private fun page(request: MockHttpServletRequestBuilder): String {
        val response = MockMvcBuilders.webAppContextSetup(webContext).build()
            .perform(request.principal(admin).requestAttr("_csrf", DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token")))
            .andReturn().response
        assertEquals(200, response.status, response.redirectedUrl ?: response.errorMessage ?: "")
        return response.contentAsString
    }

    private fun admin(discordId: Long): OAuth2AuthenticationToken {
        val user = userRepository.save(User(username = "Admin", discordIdLong = discordId))
        webUserRepository.save(WebUser(user = user, administratorGranted = true, webUserActive = true, language = "de"))
        val principal = DefaultOAuth2User(listOf(SimpleGrantedAuthority("ROLE_USER")), mapOf("id" to "$discordId"), "id")
        return OAuth2AuthenticationToken(principal, principal.authorities, "discord")
    }

    companion object {
        private val MAIN = ServerKey("render-main")
        private val OTHER = ServerKey("render-other")
        private val NEXT_DISCORD_ID = AtomicLong(610L)
        private const val PLAYER_DISCORD_ID = 690L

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
