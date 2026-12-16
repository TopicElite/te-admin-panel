package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.discord.gateway.BindingOption
import de.topicelite.admin_panel.discord.gateway.BindingRow
import de.topicelite.admin_panel.discord.gateway.BindingSection
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.DiscordGatewayStatus
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.driver.controllers.SettingsTabs
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRepository
import de.topicelite.admin_panel.gameserver.GameServerRoleRepository
import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.CheckResult
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingsService
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doReturn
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
 * The guide's pages render with the real templates and services, with and without a connected bot,
 * and its forms go through the settings endpoints and back to the step.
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
class SetupGuidePagesTest {

    @Autowired
    lateinit var webContext: WebApplicationContext

    @Autowired
    lateinit var userRepository: UserRepository

    @Autowired
    lateinit var webUserRepository: WebUserRepository

    @Autowired
    lateinit var settingsService: SettingsService

    @Autowired
    lateinit var guide: SetupGuide

    @Autowired
    lateinit var settingsTabs: SettingsTabs

    @Autowired
    lateinit var gameServerRepository: GameServerRepository

    @Autowired
    lateinit var gameServerRoleRepository: GameServerRoleRepository

    @MockitoSpyBean
    lateinit var bindingForm: DiscordBindingForm

    @MockitoSpyBean
    lateinit var gateway: DiscordGateway

    @Test
    fun `overview lists the steps without a bot, roles wait for it`() {
        val html = html(get("/settings/guide"), admin(301L))

        assertContains(html, "Zusammenfassung")
        listOf("Erscheinungsbild", "Module wählen", "Discord-Bot", "Rollen", "Kanäle", "FiveM-Server", "Team und Admins").forEach {
            assertContains(html, it)
        }
        assertContains(html, "Zuerst: Discord-Bot.")
        assertContains(html, """href="/settings/guide"""", message = "the guide is a tab of the settings")
    }

    @Test
    fun `every step page renders without a bot`() {
        val admin = admin(302L)
        guide.progress().entries.forEach { entry ->
            val html = html(get("/settings/guide/${entry.step.key}"), admin)
            assertContains(html, TestMessages.german(UiMessage(entry.step.purposeKey)))
            assertContains(html, entry.step.docsLink)
        }
    }

    @Test
    fun `the bot step explains the portal and posts only its own fields`() {
        val html = html(get("/settings/guide/discord-bot"), admin(303L))

        assertContains(html, "Server Members Intent")
        assertContains(html, """name="fields" value="discord.bot-token,discord.guild-id,discord.sends-to-discord"""")
        assertContains(html, """name="guide" value="discord-bot"""")
        assertContains(html, """name="discord.sends-to-discord"""", message = "DOK-004: the switch for a second instance is part of the step")
        assertContains(html, TestMessages.german(UiMessage("guide.bot.sends")))
        assertFalse(html.contains("""name="discord.whitelist-required""""), "other flags of the tab are not part of the step")
    }

    @Test
    fun `the bot step switches sending off for a second instance`() {
        try {
            val response = perform(
                post("/settings/discord").param("fields", "discord.guild-id,discord.sends-to-discord").param("guide", "discord-bot")
                    .param("discord.guild-id", "123456789012345678"),
                admin(317L),
            )
            assertEquals("/settings/guide/discord-bot", response.redirectedUrl)
            assertEquals(false, settingsService.find(DiscordSettings.SENDS_TO_DISCORD), "unchecked and shown = off")
        } finally {
            settingsService.clear(DiscordSettings.SENDS_TO_DISCORD, "Test")
            settingsService.clear(DiscordSettings.GUILD_ID, "Test")
        }
    }

    @Test
    fun `a partial save keeps the other flags and lands back on the step`() {
        settingsService.update(DiscordSettings.WHITELIST_REQUIRED, "true", "Test")
        try {
            val response = perform(
                post("/settings/discord").param("fields", "discord.guild-id").param("guide", "discord-bot")
                    .param("discord.guild-id", "123456789012345678"),
                admin(304L),
            )
            assertEquals("/settings/guide/discord-bot", response.redirectedUrl)
            assertEquals("123456789012345678", settingsService.find(DiscordSettings.GUILD_ID))
            assertEquals(true, settingsService.find(DiscordSettings.WHITELIST_REQUIRED))
            assertEquals(true, settingsService.find(DiscordSettings.SENDS_TO_DISCORD))
        } finally {
            settingsService.clear(DiscordSettings.WHITELIST_REQUIRED, "Test")
            settingsService.clear(DiscordSettings.GUILD_ID, "Test")
        }
    }

    @Test
    fun `an invalid value stays in the step as an error`() {
        val admin = admin(305L)
        val response = perform(
            post("/settings/discord").param("fields", "discord.guild-id").param("guide", "discord-bot").param("discord.guild-id", "abc"),
            admin,
        )
        assertEquals("/settings/guide/discord-bot", response.redirectedUrl)
        assertEquals(null, settingsService.find(DiscordSettings.GUILD_ID))

        val page = html(get("/settings/guide/discord-bot").flashAttr("errors", listOf("Server-ID (Guild): Discord-ID: 15–22 Ziffern")), admin)
        assertContains(page, "15–22 Ziffern")
    }

    @Test
    fun `with a bot the roles step shows only the role dropdowns`() {
        doReturn(DiscordGatewayStatus.READY).`when`(gateway).status
        doReturn(listOf(
            BindingSection(UiMessage("settings.bindings.section.roles"), listOf(
                BindingRow("role.TEAM", RoleBindingPurpose.TEAM.labelKey, RoleBindingPurpose.TEAM.descriptionKey, multiple = true, options = listOf(BindingOption(10, "@Lead", selected = true))),
            )),
        )).`when`(bindingForm).roleSections()

        val html = html(get("/settings/guide/discord-roles"), admin(306L))

        assertContains(html, Regex("""<select[^>]*name="role\.TEAM""""))
        assertContains(html, """name="part" value="ROLES"""")
        assertFalse(html.contains("""name="channel."""), "channel dropdowns belong to the next step")
    }

    @Test
    fun `skipping moves on and shows in the summary until resumed`() {
        val admin = admin(307L)

        val response = perform(post("/settings/guide/discord-channels/skip"), admin)
        assertEquals("/settings/guide/servers", response.redirectedUrl)
        assertEquals(StepState.SKIPPED, guide.progress().find("discord-channels")!!.state)

        perform(post("/settings/guide/discord-channels/resume"), admin)
        assertEquals(StepState.WAITING, guide.progress().find("discord-channels")!!.state)
    }

    @Test
    fun `admins see owner-only steps but cannot skip them`() {
        val admin = admin(308L)

        assertContains(html(get("/settings/guide/team"), admin), "Diesen Schritt richten nur Owner ein")
        perform(post("/settings/guide/team/skip"), admin)
        assertTrue(guide.progress().find("team")!!.state != StepState.SKIPPED)
    }

    @Test
    fun `the dashboard shows the card to admins while something is open`() {
        val html = html(get("/dashboard"), admin(309L))

        assertContains(html, "id=\"guideCardTitle\"")
        assertContains(html, """href="/settings/guide/""")
    }

    @Test
    fun `two test servers ask for the workshop, the choice comes back to the step`() {
        val admin = admin(311L)
        val servers = gameServerRepository.saveAll(
            listOf(
                GameServer(key = "guide-a", name = "Test A", kind = GameServerKind.TEST, sortOrder = 1, primaryServer = true, databaseHost = "game-db"),
                GameServer(key = "guide-b", name = "Test B", kind = GameServerKind.TEST, sortOrder = 2),
            )
        )
        try {
            assertEquals(StepState.OPEN, guide.progress().find("servers")!!.state)
            val html = html(get("/settings/guide/servers"), admin)
            assertContains(html, """action="/settings/servers/roles"""")
            assertContains(html, """name="role" value="WORKSHOP"""")
            assertContains(html, "Mehrere Testserver: wähle einen aus.")

            val response = perform(
                post("/settings/servers/roles").param("role", "WORKSHOP").param("server", "guide-b").param("guide", "servers"),
                admin,
            )
            assertEquals("/settings/guide/servers", response.redirectedUrl)
            val step = guide.progress().find("servers")!!.status
            assertEquals(StepState.DONE, step.state)
            assertContains(TestMessages.german(step.detail!!), "Arbeitsserver Test B")
        } finally {
            gameServerRoleRepository.deleteAll()
            gameServerRepository.deleteAll(servers)
        }
    }

    @Test
    fun `the module tab still renders its table`() {
        val html = html(get("/settings/modules"), admin(310L))

        assertContains(html, "Abschalten")
        assertFalse(html.contains("""name="guide""""), "outside the guide no form carries the step")
    }

    @Test
    fun `the item image tab shows the source, its addresses and the connection test`() {
        val admin = admin(312L)
        val html = html(get("/settings/item-images"), admin)

        assertContains(html, Regex("""<select[^>]*name="item-images\.source""""))
        assertContains(html, Regex("""<option value="panel"[^>]*selected"""))
        assertContains(html, "setr inventory:imagepath &quot;http://localhost:8080/item-images&quot;")
        assertContains(html, """action="/settings/item-images/test"""")

        val response = perform(post("/settings/item-images/test"), admin)
        assertEquals("/settings/item-images", response.redirectedUrl)

        val failed = CheckResult(UiMessage("integration.check.item-images.test-image"), false, UiMessage("integration.check.item-images.test-image.missing", "water.png"))
        val page = html(get("/settings/item-images").flashAttr("checks", listOf(failed)), admin)
        assertContains(page, "Verbindungstest")
        assertContains(page, "Testbild")
        assertContains(page, "water.png fehlt")
        val english = html(get("/settings/item-images").flashAttr("checks", listOf(failed)), admin(313L, "en"))
        assertContains(english, "Connection test")
        assertContains(english, "water.png is missing")
    }

    /**
     * A key missing in a message file shows as `??key_de??` (Thymeleaf) or `??key??` (`PanelMessages`).
     * Every page of the settings area renders in both languages without one.
     */
    @Test
    fun `settings pages show no missing message in either language`() {
        val pages = settingsTabs.all().map { "/settings/${it.slug}" } +
            guide.progress().entries.map { "/settings/guide/${it.step.key}" } +
            SettingCategory.entries.filter { it.integration }.map { settingsTabs.pathOf(it) }
        listOf("de", "en").forEachIndexed { index, language ->
            val admin = admin(320L + index, language)
            pages.forEach { path ->
                val response = perform(get(path), admin)
                // integration pages of a switched-off module answer 404; everything else has to render
                if (response.status == 404 && "/integrations/" in path) return@forEach
                assertEquals(200, response.status, "$path ($language): ${response.redirectedUrl ?: response.errorMessage}")
                val missing = MISSING_MESSAGE.findAll(response.contentAsString).map { it.value }.distinct().toList()
                assertEquals(emptyList(), missing, "$path ($language)")
            }
        }
    }

    private fun html(request: AbstractMockHttpServletRequestBuilder<*>, user: OAuth2AuthenticationToken): String {
        val response = perform(request, user)
        assertEquals(200, response.status, response.redirectedUrl ?: response.errorMessage ?: "")
        return response.contentAsString
    }

    /** An admin with [language] in the profile; the assertions of this class are German. */
    private fun admin(discordId: Long, language: String = "de"): OAuth2AuthenticationToken {
        val user = userRepository.save(User(username = "Admin", discordIdLong = discordId))
        webUserRepository.save(WebUser(user = user, administratorGranted = true, webUserActive = true, language = language))
        val principal = DefaultOAuth2User(listOf(SimpleGrantedAuthority("ROLE_USER")), mapOf("id" to "$discordId"), "id")
        return OAuth2AuthenticationToken(principal, principal.authorities, "discord")
    }

    private fun perform(request: AbstractMockHttpServletRequestBuilder<*>, user: OAuth2AuthenticationToken): MockHttpServletResponse =
        MockMvcBuilders.webAppContextSetup(webContext).build()
            .perform(request.principal(user).requestAttr("_csrf", DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token")))
            .andReturn().response

    companion object {
        private val MISSING_MESSAGE = Regex("""\?\?[A-Za-z0-9][A-Za-z0-9._-]*\?\?""")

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
