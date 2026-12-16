package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.AdminPanelApplication
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.SecretCipher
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The database page renders with the real template against the ESX mini schema: detection, check, dry run, an
 * override with its suggestion, export and import. Same context as the other page tests (same properties and
 * spy beans), so no second application starts.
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
class GameSchemaPagesTest {

    @Autowired lateinit var webContext: WebApplicationContext
    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var webUserRepository: WebUserRepository
    @Autowired lateinit var serverRepository: GameServerRepository
    @Autowired lateinit var overrides: GameSchemaOverrideRepository
    @Autowired lateinit var plateRepository: PlateSettingRepository
    @Autowired lateinit var selections: GameSchemaSelectionRepository
    @Autowired lateinit var schemas: GameSchemaService
    @Autowired lateinit var cipher: SecretCipher

    @MockitoSpyBean lateinit var bindingForm: DiscordBindingForm
    @MockitoSpyBean lateinit var gateway: DiscordGateway

    @AfterEach
    fun cleanUp() {
        serverRepository.findByKey(KEY)?.let { server ->
            overrides.findAllByServerIdOrderByEntityAscFieldAsc(server.id!!).forEach(overrides::delete)
            if (plateRepository.existsById(server.id!!)) plateRepository.deleteById(server.id!!)
            serverRepository.delete(server)
        }
    }

    private fun server(database: String = "esx"): GameServer {
        val db = GameTestDatabases.connection(database)
        return serverRepository.save(
            GameServer(
                key = KEY, name = "Schema Test", databaseHost = db.host, databasePort = db.port, databaseName = db.database,
                databaseUser = db.user, databasePasswordCipher = cipher.encrypt(db.password),
            )
        )
    }

    @Test
    fun `the page shows the detected profiles, the check and the dry run`() {
        server()
        val admin = admin(501L)
        val html = page(get("/settings/servers/$KEY/database"), admin)
        assertContains(html, "ESX Legacy")
        assertContains(html, "Vermutung aus den Tabellen")
        assertContains(html, "te_bridge hat die gestarteten Resources noch nicht gemeldet")
        assertFalse(html.contains(">Spalte fehlt<"), "status badge of a missing column")

        val probe = page(get("/settings/servers/$KEY/database").param("probe", "true"), admin)
        assertContains(probe, "Probelauf")
        assertContains(probe, "Adler")

        val plates = page(get("/settings/servers/$KEY/database").param("suggest", "PLATE"), admin)
        assertContains(plates, "vehicle_parking.plate")
        assertContains(plates, "Übernehmen")
        val characters = page(get("/settings/servers/$KEY/database").param("suggest", "CHARACTER_ID"), admin)
        assertContains(characters, "Keine weiteren Spalten gefunden.")
    }

    @Test
    fun `profiles follow the resources te_bridge reports`() {
        server().let { it.resources = """[{"name":"es_extended","version":"1.12.4"},{"name":"lb-phone"}]"""; serverRepository.save(it) }
        val html = page(get("/settings/servers/$KEY/database"), admin(505L))
        assertContains(html, "Resource läuft (es_extended)")
        assertContains(html, "Resource läuft")
        // ox_inventory: its table is in the ESX test schema, but te_bridge does not report the resource
        assertContains(html, "Die Tabellen sind da, aber te_bridge meldet die Resource nicht als gestartet")
        assertFalse(html.contains("te_bridge hat die gestarteten Resources noch nicht gemeldet"))
    }

    @Test
    fun `a guessed script profile is explained and can be unticked while the choice stays automatic`() {
        val server = server()
        val admin = admin(508L)
        val html = page(get("/settings/servers/$KEY/database"), admin)
        assertContains(html, "genommen, weil die Tabellen da sind")
        assertContains(html, "Ein erkanntes Profil ohne Haken bleibt draußen")

        perform(
            post("/settings/servers/$KEY/database/profiles").param("scriptMode", "auto")
                .param("scripts", "esx_multicharacter").param("scripts", "lb-phone").param("scripts", "esx_vehicleshop"),
            admin,
        )
        val row = selections.findById(server.id!!).get()
        assertNull(row.scriptProfiles, "the choice stays automatic")
        assertEquals("ox_inventory", row.excludedScripts)
        val choice = schemas.choice(serverRepository.findByKey(KEY)!!)
        assertEquals(setOf("esx_multicharacter", "lb-phone", "esx_vehicleshop"), choice.scripts.map { it.key }.toSet())
        assertContains(page(get("/settings/servers/$KEY/database"), admin), "abgewählt")

        perform(post("/settings/servers/$KEY/database/profiles").param("scriptMode", "auto")
            .param("scripts", "esx_multicharacter").param("scripts", "lb-phone").param("scripts", "ox_inventory")
            .param("scripts", "esx_vehicleshop"), admin)
        assertNull(selections.findById(server.id!!).get().excludedScripts, "ticked again: nothing left out")
    }

    @Test
    fun `default slots come from the multicharacter profile and can be set per server`() {
        server()
        val admin = admin(509L)
        val html = page(get("/settings/servers/$KEY/database"), admin)
        assertContains(html, "Standard-Slots")
        assertContains(html, "(aus esx_multicharacter)")
        perform(post("/settings/servers/$KEY/database/character-slots").param("mode", "value").param("slots", "3"), admin)
        assertEquals(3, schemas.schemaOf(serverRepository.findByKey(KEY)!!).defaultSlots)
        assertContains(overrides.findAllByServerIdOrderByEntityAscFieldAsc(serverRepository.findByKey(KEY)!!.id!!).single().mappingJson, "3")
        perform(post("/settings/servers/$KEY/database/character-slots").param("mode", "value").param("slots", "99"), admin)
        assertEquals(3, schemas.schemaOf(serverRepository.findByKey(KEY)!!).defaultSlots, "out of range: nothing stored")
        perform(post("/settings/servers/$KEY/database/character-slots").param("mode", "profile"), admin)
        assertEquals(4, schemas.schemaOf(serverRepository.findByKey(KEY)!!).defaultSlots)
    }

    @Test
    fun `an override is checked, exported and replaced by an import`() {
        server()
        val admin = admin(502L)
        val saved = perform(
            post("/settings/servers/$KEY/database/field").param("entity", "character").param("field", "firstName")
                .param("mode", "column").param("column", "first_name"),
            admin,
        )
        assertEquals("/settings/servers/$KEY/database", saved.redirectedUrl)
        val html = page(get("/settings/servers/$KEY/database"), admin)
        assertContains(html, ">Spalte fehlt<")
        assertContains(html, "Ähnlich: firstname")

        val export = perform(get("/settings/servers/$KEY/database/export"), admin)
        assertEquals(200, export.status)
        assertContains(export.contentAsString, "first_name")

        perform(
            post("/settings/servers/$KEY/database/import").param("yaml", "key: other\nkind: override\nentities:\n  character:\n    fields:\n      license: ~\n"),
            admin,
        )
        val after = overrides.findAllByServerIdOrderByEntityAscFieldAsc(serverRepository.findByKey(KEY)!!.id!!)
        assertEquals(listOf("license"), after.map { it.field })
        assertTrue(after.single().mappingJson.contains("absent"))
    }

    @Test
    fun `the character key format is shown, suggested from the rows and stored as an override`() {
        server("esx_single")
        val admin = admin(504L)
        val html = page(get("/settings/servers/$KEY/database"), admin)
        assertContains(html, "Charakter-Kennung")
        assertContains(html, "char{slot}:{license}")
        assertContains(html, "Vorschlag aus den Zeilen")
        assertContains(html, "0 von 1 gelesenen Kennungen passen")

        val saved = perform(post("/settings/servers/$KEY/database/character-id").param("mode", "format").param("format", "{license}"), admin)
        assertEquals("/settings/servers/$KEY/database", saved.redirectedUrl)
        val after = page(get("/settings/servers/$KEY/database").param("probe", "true"), admin)
        assertContains(after, "1 von 1 gelesenen Kennungen passen")
        assertContains(after, "ein Charakter je Spieler, keine Slot-Funktionen")
        assertFalse(after.contains("Vorschlag aus den Zeilen"))
        assertContains(after, "(aus $KEY)")
        val rows = overrides.findAllByServerIdOrderByEntityAscFieldAsc(serverRepository.findByKey(KEY)!!.id!!)
        assertEquals(listOf(GameSchemaOverride.CHARACTER_ID), rows.map { it.entity })

        perform(post("/settings/servers/$KEY/database/character-id").param("mode", "format").param("format", "{slot}{license}"), admin)
        assertContains(overrides.findAllByServerIdOrderByEntityAscFieldAsc(serverRepository.findByKey(KEY)!!.id!!).single().mappingJson, "{license}")
        perform(post("/settings/servers/$KEY/database/character-id").param("mode", "profile"), admin)
        assertTrue(overrides.findAllByServerIdOrderByEntityAscFieldAsc(serverRepository.findByKey(KEY)!!.id!!).isEmpty())
    }

    @Test
    fun `plate settings are stored per server, the places are searched and can be left on the old plate`() {
        server()
        val admin = admin(506L)
        val id = serverRepository.findByKey(KEY)!!.id!!
        val html = page(get("/settings/servers/$KEY/database"), admin)
        assertContains(html, "Fundstellen beim Kennzeichenwechsel")
        assertContains(html, "@@@ ###")
        assertFalse(plateRepository.existsById(id), "no row until something is saved: the behaviour from before")

        val saved = perform(post("/settings/servers/$KEY/database/plates/comparison").param("trimEdges", "true"), admin)
        assertEquals("/settings/servers/$KEY/database#plates", saved.redirectedUrl)
        plateRepository.findById(id).get().let {
            assertFalse(it.ignoreCase)
            assertTrue(it.trimEdges)
        }

        perform(post("/settings/servers/$KEY/database/plates/format").param("pattern", "ls ####").param("maxLength", "7"), admin)
        assertEquals("LS ####" to 7, plateRepository.findById(id).get().let { it.formatPattern to it.maxLength })
        perform(post("/settings/servers/$KEY/database/plates/format").param("pattern", "ABC 123").param("maxLength", "8"), admin)
        assertEquals("LS ####", plateRepository.findById(id).get().formatPattern, "a pattern without placeholder is refused")

        val places = page(get("/settings/servers/$KEY/database").param("plates", "true"), admin)
        assertContains(places, "3 Kennzeichen der Fahrzeugtabelle")
        assertContains(places, "impound_records.plate")
        assertContains(places, "gehört zum Fahrzeug, wird immer umgeschrieben")

        val columns = perform(
            post("/settings/servers/$KEY/database/plates/columns")
                .param("listed", "impound_records.plate", "owned_vehicles.plate"),
            admin,
        )
        assertEquals("/settings/servers/$KEY/database?plates=true#plates", columns.redirectedUrl)
        assertEquals("impound_records.plate", plateRepository.findById(id).get().keptColumns, "the vehicle row always moves")
        assertContains(page(get("/settings/servers/$KEY/database"), admin), "Bleiben auf dem alten Kennzeichen")

        perform(post("/settings/servers/$KEY/database/plates/columns").param("listed", "impound_records.plate").param("rewrite", "impound_records.plate"), admin)
        assertEquals(null, plateRepository.findById(id).get().keptColumns)
    }

    @Test
    fun `a broken name is rejected and nothing is stored`() {
        server()
        val admin = admin(503L)
        perform(
            post("/settings/servers/$KEY/database/field").param("entity", "character").param("field", "firstName")
                .param("mode", "column").param("column", "name`; DROP TABLE users"),
            admin,
        )
        assertTrue(overrides.findAllByServerIdOrderByEntityAscFieldAsc(serverRepository.findByKey(KEY)!!.id!!).isEmpty())
    }

    private fun page(request: AbstractMockHttpServletRequestBuilder<*>, user: OAuth2AuthenticationToken): String {
        val response = perform(request, user)
        assertEquals(200, response.status, response.redirectedUrl ?: response.errorMessage ?: "")
        return response.contentAsString
    }

    private fun admin(discordId: Long): OAuth2AuthenticationToken {
        val user = userRepository.save(User(username = "Admin", discordIdLong = discordId))
        webUserRepository.save(WebUser(user = user, administratorGranted = true, webUserActive = true, language = "de"))
        val principal = DefaultOAuth2User(listOf(SimpleGrantedAuthority("ROLE_USER")), mapOf("id" to "$discordId"), "id")
        return OAuth2AuthenticationToken(principal, principal.authorities, "discord")
    }

    private fun perform(request: AbstractMockHttpServletRequestBuilder<*>, user: OAuth2AuthenticationToken): MockHttpServletResponse =
        MockMvcBuilders.webAppContextSetup(webContext).build()
            .perform(request.principal(user).requestAttr("_csrf", DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token")))
            .andReturn().response

    companion object {
        private const val KEY = "schema-test"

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
