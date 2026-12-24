package de.topicelite.admin_panel.driver.controllers.api.v1

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiTokenService
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.SettingsService
import jakarta.servlet.Filter
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mariadb.MariaDBContainer
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals

/**
 * The language of errors, through the real security chain: the API answers in English although the token owner and the
 * panel are set to German, while the pages show the same check of the same service in the reader's language.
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
class ApiErrorLanguageTest {

    @Autowired lateinit var webContext: WebApplicationContext
    @Autowired lateinit var users: UserRepository
    @Autowired lateinit var webUsers: WebUserRepository
    @Autowired lateinit var tokens: ApiTokenService
    @Autowired lateinit var settings: SettingsService

    @MockitoSpyBean lateinit var bindingForm: DiscordBindingForm
    @MockitoSpyBean lateinit var gateway: DiscordGateway

    private lateinit var api: MockMvc
    private lateinit var pages: MockMvc

    @BeforeEach
    fun germanPanel() {
        settings.update(LanguageSettings.DEFAULT_LANGUAGE, "de", "test")
        api = MockMvcBuilders.webAppContextSetup(webContext)
            .addFilters<DefaultMockMvcBuilder>(webContext.getBean("springSecurityFilterChain", Filter::class.java)).build()
        pages = MockMvcBuilders.webAppContextSetup(webContext).build()
    }

    @AfterEach
    fun defaultLanguage() {
        settings.update(LanguageSettings.DEFAULT_LANGUAGE, "en", "test")
    }

    @Test
    fun `the security chain answers in English`() {
        assertError(401, "MISSING_TOKEN", "The header “Authorization: Bearer tep_…” is missing.", HttpMethod.GET, "/api/v1/me", token = null)
        assertError(401, "INVALID_TOKEN", "The token is missing or has the wrong format (tep_…).", HttpMethod.GET, "/api/v1/me", token = "tep_short")
        val itemsOnly = token(ApiTokenScope.ITEMS_READ)
        assertError(403, "MISSING_SCOPE", "The token lacks the scope for this endpoint, or the endpoint does not exist.",
            HttpMethod.POST, "/api/v1/items", itemsOnly, "{}")
        assertError(403, "MISSING_SCOPE", "The token lacks the scope for this endpoint, or the endpoint does not exist.",
            HttpMethod.GET, "/api/v1/nowhere", itemsOnly)
        assertError(403, "IP_NOT_ALLOWED", "This token is only valid for its stored IP addresses. Your request came from 127.0.0.1.",
            HttpMethod.GET, "/api/v1/me", token(ApiTokenScope.ITEMS_READ, ip = "198.51.100.7"))
    }

    @Test
    fun `controllers and body checks answer in English`() {
        val token = token(ApiTokenScope.ITEMS_READ, ApiTokenScope.ITEMS_WRITE, ApiTokenScope.DEPLOY_CREATE)
        assertError(404, "NOT_FOUND", "Item “nothing” not found.", HttpMethod.GET, "/api/v1/items/nothing", token)
        assertError(400, "INVALID_JSON", "The body is not a valid JSON object.", HttpMethod.POST, "/api/v1/items", token, "{")
        assertError(400, "INVALID_FIELD", "Field “name”: required, must not be empty.", HttpMethod.POST, "/api/v1/items", token, "{}")
        assertError(400, "INVALID_FIELD", "Field “changelogMessage”: Point 1 has 201 characters, 200 are allowed.",
            HttpMethod.POST, "/api/v1/deploy-requests", token, """{"filePaths":["a"],"changelogMessage":"${"x".repeat(201)}"}""")
        assertError(422, "INVALID_PATHS", "Path “../a” is not valid (resources root, “.” or “..”).",
            HttpMethod.POST, "/api/v1/deploy-requests", token,
            """{"filePaths":["../a"],"changelogMessage":"x","category":"SCRIPT","changeType":"NEW"}""")
    }

    @Test
    fun `a check of the services is English in the API and in the reader's language on the page`() {
        val token = token(ApiTokenScope.ITEMS_WRITE, ApiTokenScope.SHOPS_WRITE)
        val badName = "Item name “a/b” is not valid: only lowercase letters, digits, “_” and “-” (key in ox_inventory and file name of the image)."
        assertError(422, "VALIDATION_FAILED", badName, HttpMethod.POST, "/api/v1/items", token, """{"name":"a/b","label":"A"}""")
        val badNumber = "Location 1: “os.exit()” is not a number (expected for example -262.9 or 315)."
        assertError(422, "VALIDATION_FAILED", badNumber, HttpMethod.POST, "/api/v1/shops", token,
            """{"shopKey":"s","label":"S","locationsText":"1|2|os.exit()"}""")

        assertEquals(badName, pageError("en", "/fivem/items", "name" to "a/b", "label" to "A"))
        assertEquals("Item-Name „a/b“ ist ungültig: nur Kleinbuchstaben, Ziffern, „_“ und „-“ (Schlüssel in ox_inventory und Dateiname des Bilds).",
            pageError("de", "/fivem/items", "name" to "a/b", "label" to "A"))
        val shop = arrayOf("shopKey" to "s", "label" to "S", "locationsText" to "1|2|os.exit()")
        assertEquals(badNumber, pageError("en", "/fivem/shops", *shop))
        assertEquals("Standort 1: „os.exit()“ ist keine Zahl (erwartet z. B. -262.9 oder 315).", pageError("de", "/fivem/shops", *shop))
    }

    private fun assertError(status: Int, code: String, message: String, method: HttpMethod, path: String, token: String?, body: String? = null) {
        val call = request(method, path)
        token?.let { call.header("Authorization", "Bearer $it") }
        body?.let { call.contentType(MediaType.APPLICATION_JSON).content(it) }
        val response = api.perform(call).andReturn().response
        val json = jacksonObjectMapper().readTree(response.getContentAsString(Charsets.UTF_8))
        assertEquals(Triple(status, code, message), Triple(response.status, json.path("code").asText(), json.path("message").asText()), "$method $path")
    }

    private fun pageError(language: String, path: String, vararg form: Pair<String, String>): Any? {
        val owner = person(language)
        val principal = DefaultOAuth2User(listOf(SimpleGrantedAuthority("ROLE_USER")), mapOf("id" to "${owner.user.discordIdLong}"), "id")
        val call = post(path).principal(OAuth2AuthenticationToken(principal, principal.authorities, "discord"))
        form.forEach { (name, value) -> call.param(name, value) }
        return pages.perform(call).andReturn().flashMap["error"]
    }

    private fun token(vararg scopes: ApiTokenScope, ip: String = "127.0.0.1"): String =
        tokens.create(person("de"), "test", scopes.toSet(), 7, ip).plaintext

    private fun person(language: String): WebUser {
        val user = users.save(User(username = "Reader", discordIdLong = NEXT_DISCORD_ID.incrementAndGet()))
        return webUsers.save(WebUser(user = user, webUserActive = true, language = language, permissions = WebUserPermissions(
            canUseApiTokens = true, canManageItems = true, canManageShops = true, canCreateDeployRequest = true,
        )))
    }

    companion object {
        private val NEXT_DISCORD_ID = AtomicLong(710L)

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
