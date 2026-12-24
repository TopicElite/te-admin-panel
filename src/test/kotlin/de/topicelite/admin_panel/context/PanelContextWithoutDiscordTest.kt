package de.topicelite.admin_panel.context

import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.branding.TestImages
import de.topicelite.admin_panel.discord.gateway.BindingOption
import de.topicelite.admin_panel.discord.gateway.BindingRow
import de.topicelite.admin_panel.discord.gateway.BindingSection
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.DiscordGatewayStatus
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.discord.gateway.DiscordUnavailableException
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServerForm
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleJobGuard
import de.topicelite.admin_panel.services.support.SupportWeeklySnapshotService
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.BrandingSettings
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.setup.SetupService
import org.junit.jupiter.api.Test
import org.springframework.aop.framework.Advised
import org.springframework.aop.support.AopUtils
import org.junit.jupiter.api.assertThrows
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockHttpSession
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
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
 * The whole panel context starts without a Discord bot token: the gateway stays NOT_CONFIGURED,
 * nothing needs a `Guild` at start-up, and the setup is reachable (no login provider either).
 */
@SpringBootTest(
    classes = [AdminPanelApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = [
        "panel.base-url=http://localhost:8080",
        // 32 zero bytes, Base64 — test key only
        "panel.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "panel.data-dir=build/tmp/context-test",
        "logging.file.name=",
    ],
)
@Testcontainers(disabledWithoutDocker = true)
class PanelContextWithoutDiscordTest {

    @Autowired
    lateinit var gateway: DiscordGateway

    @Autowired
    lateinit var setupService: SetupService

    @Autowired
    lateinit var webContext: WebApplicationContext

    @Autowired
    lateinit var userRepository: UserRepository

    @Autowired
    lateinit var webUserRepository: WebUserRepository

    @Autowired
    lateinit var gameServers: GameServerService

    @Autowired
    lateinit var settingsService: SettingsService

    @MockitoSpyBean
    lateinit var bindingForm: DiscordBindingForm

    @Autowired
    lateinit var snapshotService: SupportWeeklySnapshotService

    @Test
    fun `panel starts without bot token`() {
        gateway.connectNow()
        assertEquals(DiscordGatewayStatus.NOT_CONFIGURED, gateway.status)
        assertNull(gateway.guild())
        assertThrows<DiscordUnavailableException> { gateway.requireGuild() }
    }

    @Test
    fun `setup mode is active without login provider`() {
        assertEquals(true, setupService.isSetupMode())
    }

    @Test
    fun `the setup starts in English and switches the language at once`() {
        val session = MockHttpSession()
        val english = perform(get("/setup").session(session)).contentAsString
        assertContains(english, "1. Language")
        assertContains(english, """value="en"""")
        assertContains(english, """value="de"""")

        assertEquals("/setup", perform(post("/setup/language").param("language", "de").session(session)).redirectedUrl)
        val german = perform(get("/setup").session(session)).contentAsString
        assertContains(german, "Ersteinrichtung")
        assertContains(german, "2. Einrichtungs-Code eingeben")
        assertContains(german, """name="shownLanguage" value="de"""", message = "the shown language goes along with the code")
        assertFalse(settingsService.isSet(LanguageSettings.DEFAULT_LANGUAGE), "without the code nothing is stored")

        assertContains(perform(get("/setup")).contentAsString, "First-run setup", message = "other visitors keep the system language")
    }

    @Test
    fun `the setup opens the session before the page renders`() {
        val result = MockMvcBuilders.webAppContextSetup(webContext).build()
            .perform(get("/setup").requestAttr("_csrf", DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token")))
            .andReturn()
        assertNotNull(result.request.getSession(false), "the CSRF token of the forms needs a session before the response is committed")
    }

    @Test
    fun `settings tab Discord says what is missing without a bot`() {
        val html = discordTab(adminId = 101L)

        assertContains(html, "nicht eingerichtet")
        assertContains(html, "sobald der Bot verbunden ist")
        assertFalse(html.contains(WHITELIST_WARNING))
    }

    @Test
    fun `settings tab Discord warns about a whitelist that cannot be checked`() {
        settingsService.update(DiscordSettings.WHITELIST_REQUIRED, "true", "Test")
        try {
            assertContains(discordTab(adminId = 103L), WHITELIST_WARNING)
        } finally {
            settingsService.clear(DiscordSettings.WHITELIST_REQUIRED, "Test")
        }
    }

    @Test
    fun `settings tab Discord renders the dropdowns`() {
        `when`(bindingForm.sections()).thenReturn(listOf(
            BindingSection(UiMessage("settings.bindings.section.roles"), listOf(
                BindingRow("role.TEAM", RoleBindingPurpose.TEAM.labelKey, RoleBindingPurpose.TEAM.descriptionKey, multiple = true, options = listOf(
                    BindingOption(10, "@Lead", selected = true), BindingOption(11, "@Support", selected = false),
                )),
                BindingRow("role.STREAMER", RoleBindingPurpose.STREAMER.labelKey, null, multiple = false, options = listOf(
                    BindingOption(12, "@Streamer", selected = false),
                )),
            )),
        ))

        val html = discordTab(adminId = 102L)

        assertContains(html, Regex("""<select[^>]*name="role\.TEAM"[^>]*multiple"""))
        assertContains(html, Regex("""<option[^>]*value="10"[^>]*selected[^>]*>@Lead"""))
        assertContains(html, "nicht zugeordnet")
        assertContains(html, """action="/settings/discord/bindings"""")
    }

    @Test
    fun `login page shows the branding and nothing from outside`() {
        settingsService.update(BrandingSettings.LOGIN_TEXT, "Hallo <b>Team</b>", "test")
        settingsService.update(BrandingSettings.PRIVACY_URL, "https://example.com/privacy", "test")

        val html = perform(get("/login")).contentAsString

        assertContains(html, "<title>TE Admin Panel - Login</title>")
        assertContains(html, "Hallo &lt;b&gt;Team&lt;/b&gt;")
        assertContains(html, """href="https://example.com/privacy"""")
        assertContains(html, "/pictures/branding/login.svg")
        assertContains(html, "/branding/theme.css?v=")
        assertFalse(html.contains("Impressum"), "no imprint is set")
        assertFalse(Regex("""<(link|script|img)[^>]+(href|src)="https?:""").containsMatchIn(html))
    }

    @Test
    fun `accent colors reach the theme`() {
        settingsService.update(BrandingSettings.ACCENT, "#ABCDEF", "test")

        val response = perform(get("/branding/theme.css"))

        assertEquals("text/css", response.contentType?.substringBefore(';'))
        assertContains(response.contentAsString, "--te-accent-base: #abcdef;")
    }

    @Test
    fun `settings tab Erscheinungsbild renders fields and upload forms`() {
        val html = page("/settings/appearance", adminId = 203L)

        assertContains(html, Regex("""<input type="color"[^>]*name="branding\.accent-solid"[^>]*value="#566a84""""))
        assertContains(html, """action="/settings/appearance/images/logo-light"""")
        assertFalse(html.contains("""name="branding.image."""), "uploads are no form fields")
    }

    @Test
    fun `settings tab Spiel-Oberflaeche offers not set and the panel accent`() {
        val html = page("/settings/game-ui", adminId = 205L)

        assertContains(html, Regex("""<select[^>]*name="game-ui\.font"[^>]*>\s*(<!--[^>]*-->\s*)?<option value="" selected="selected">"""))
        assertContains(html, Regex("""<input type="text"[^>]*name="game-ui\.accent""""))
        assertContains(html, """data-action="usePanelAccent"""")
        // Another test of this context changes the panel accent: any color will do
        assertContains(html, Regex("""data-value="#[0-9a-fA-F]{6}""""))
    }

    @Test
    fun `an uploaded image is public under a new address until it is reset`() {
        val admin = admin(204L)
        fun upload(bytes: ByteArray) = perform(
            multipart("/settings/appearance/images/favicon").file(MockMultipartFile("image", "../x.html", "text/html", bytes)).principal(admin),
        )

        upload("<svg onload='alert(1)'/>".toByteArray())
        assertFalse(settingsService.isSet(BrandingSettings.FAVICON))

        upload(TestImages.png(32, 32))
        val fileName = settingsService.get(BrandingSettings.FAVICON)
        val image = perform(get("/branding/$fileName"))
        assertEquals("image/png", image.contentType)
        assertEquals("nosniff", image.getHeader("X-Content-Type-Options"))
        assertContains(perform(get("/login")).contentAsString, "/branding/$fileName")

        upload(TestImages.png(48, 48))
        assertEquals(404, perform(get("/branding/$fileName")).status)
        assertEquals(404, perform(get("/branding/application.properties")).status)

        perform(post("/settings/appearance/images/favicon/reset").principal(admin))
        assertEquals("/pictures/branding/favicon-32.png", perform(get("/favicon.ico")).redirectedUrl)
    }

    @Test
    fun `servers are set up and txAdmin opens without a bot`() {
        assertContains(page("/settings/servers", adminId = 106L), "Server anlegen")
        gameServers.create(GameServerForm(name = "Testserver", txAdminUrl = "http://127.0.0.1:1", txAdminPassword = "s3cret"), "Test")

        val html = page("/settings/servers/testserver", adminId = 104L)
        assertContains(html, "txAdmin-Passwort leeren")
        assertFalse(html.contains("s3cret"))
        assertContains(page("/fivem/txadmin", adminId = 105L), "Wartungsmodus")
    }

    @Test
    fun `scheduled jobs run through the module guard`() {
        assertTrue(AopUtils.isAopProxy(snapshotService))
        assertTrue((snapshotService as Advised).advisors.any { it.advice is ModuleJobGuard })
    }

    private fun discordTab(adminId: Long): String = page("/settings/discord", adminId)

    private fun page(path: String, adminId: Long): String {
        val response = perform(get(path).principal(admin(adminId)))
        assertEquals(200, response.status)
        return response.contentAsString
    }

    private fun admin(discordId: Long): OAuth2AuthenticationToken {
        val user = userRepository.save(User(username = "Admin", discordIdLong = discordId))
        webUserRepository.save(WebUser(user = user, administratorGranted = true, webUserActive = true, language = "de"))
        val principal = DefaultOAuth2User(listOf(SimpleGrantedAuthority("ROLE_USER")), mapOf("id" to "$discordId"), "id")
        return OAuth2AuthenticationToken(principal, principal.authorities, "discord")
    }

    private fun perform(request: AbstractMockHttpServletRequestBuilder<*>): MockHttpServletResponse =
        MockMvcBuilders.webAppContextSetup(webContext).build()
            .perform(request.requestAttr("_csrf", DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token")))
            .andReturn().response

    companion object {
        private const val WHITELIST_WARNING = "Niemand kann dem FiveM-Server beitreten"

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
