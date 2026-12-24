package de.topicelite.admin_panel.scriptmodules.world

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.BlipColors
import de.topicelite.admin_panel.models.fiveMDatabase.JobVec3
import de.topicelite.admin_panel.modules.ResourceState
import de.topicelite.admin_panel.modules.ScriptResources
import de.topicelite.admin_panel.services.fivem.FiveMCallResult
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.time.PanelTimeDialect
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.thymeleaf.IEngineConfiguration
import org.thymeleaf.spring6.SpringTemplateEngine
import org.thymeleaf.spring6.view.ThymeleafViewResolver
import org.thymeleaf.templatemode.TemplateMode
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver
import org.thymeleaf.templateresolver.StringTemplateResolver
import org.thymeleaf.templateresource.ITemplateResource
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `/fivem/world` in both languages: every tab renders without a missing text, messages come in the user's language. */
class WorldPageTest {
    private val source = PanelMessageSource()
    private val messages = PanelMessages(source)
    private val webUser = WebUser(
        user = User(username = "Admin", discordIdLong = 1L),
        permissions = WebUserPermissions().apply { moduleRights.addAll(listOf(WorldModule.VIEW, WorldModule.MANAGE, WorldModule.POPULATION)) },
    )
    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val service: FiveMWorldService = mock(FiveMWorldService::class.java)
    private val logRepository: WorldActionLogRepository = mock(WorldActionLogRepository::class.java)
    private val settings: WorldSettingsService = mock(WorldSettingsService::class.java)
    private val resources: ScriptResources = mock(ScriptResources::class.java)
    private val authentication = TestingAuthenticationToken("user", "password")

    private val population = WorldPopulation(50, 25, 10, 0, true, false, false, true, false, false, "false", "Panel: Admin")

    private class FrameStubResolver : StringTemplateResolver() {
        override fun computeTemplateResource(
            configuration: IEngineConfiguration?, ownerTemplate: String?, template: String?, templateResolutionAttributes: MutableMap<String, Any>?,
        ): ITemplateResource? = if (template != "fragments/layout") null else super.computeTemplateResource(configuration, ownerTemplate, FRAME, templateResolutionAttributes)
    }

    private val mvc: MockMvc = run {
        `when`(login.getWebUser(authentication as Authentication)).thenReturn(webUser)
        `when`(resources.state(WorldModule.KEY)).thenReturn(ResourceState.RUNNING)
        `when`(service.installed()).thenReturn(true)
        `when`(service.blips()).thenReturn(listOf(WorldBlip(1, "Hospital car park", 61, 2, 0.8, JobVec3(1.0, 2.0, 3.0), true, true, null)))
        `when`(service.npcs()).thenReturn(listOf(WorldNpc(2, "Dealer", "a_m_m_farmer_01", JobVec3(1.0, 2.0, 3.0), 90.0, "", false, null)))
        `when`(service.elevators()).thenReturn(
            listOf(WorldElevator(3, "FIB", listOf(WorldFloor("Lobby", JobVec3(1.0, 2.0, 3.0), 0.0), WorldFloor("Roof", JobVec3(1.0, 2.0, 9.0), 0.0, jobs = mapOf("police" to 2), arrivalOnly = true)), true, true, null)),
        )
        `when`(service.population()).thenReturn(population)
        `when`(settings.read()).thenReturn(WorldSettings(populationEnabled = false, changedInPanel = setOf(WorldSettings.POPULATION_ENABLED)))
        `when`(logRepository.findTop20ByActionOrderByCreatedAtDescIdDesc(WorldController.POPULATION))
            .thenReturn(listOf(WorldActionLog(action = WorldController.POPULATION, detail = "before\nafter", createdBy = webUser.user)))
        val engine = SpringTemplateEngine().apply {
            addTemplateResolver(FrameStubResolver().apply { order = 1; checkExistence = true; templateMode = TemplateMode.HTML })
            addTemplateResolver(ClassLoaderTemplateResolver().apply { order = 2; prefix = "templates/"; suffix = ".html"; characterEncoding = "UTF-8" })
            setTemplateEngineMessageSource(source)
            addDialect(PanelTimeDialect())
        }
        val views = ThymeleafViewResolver().apply { templateEngine = engine; characterEncoding = "UTF-8" }
        MockMvcBuilders.standaloneSetup(WorldController(login, service, settings, logRepository, resources, messages)).setViewResolvers(views).build()
    }

    private fun perform(request: MockHttpServletRequestBuilder, locale: Locale) =
        mvc.perform(request.principal(authentication).locale(locale).requestAttr("_csrf", DefaultCsrfToken("X-CSRF", "_csrf", "token"))).andReturn()

    @Test
    fun `every tab renders in both languages without a missing text`() {
        PanelLanguage.entries.forEach { language ->
            listOf("blips", "npcs", "elevators", "population").forEach { tab ->
                val response = perform(get("/fivem/world").param("tab", tab), language.locale).response
                assertEquals(200, response.status, "$tab/${language.tag}")
                assertFalse("??" in response.contentAsString, "$tab/${language.tag}: missing text")
            }
        }
    }

    @Test
    fun `the page speaks the language of the user`() {
        val english = perform(get("/fivem/world").param("tab", "blips"), Locale.ENGLISH).response.contentAsString
        assertContains(english, "+ Create blip")
        assertContains(english, "Green")
        assertContains(english, "“Hospital car park” disappears")
        val german = perform(get("/fivem/world").param("tab", "population"), Locale.GERMAN).response.contentAsString
        assertContains(german, "Wie viel ist los?")
        assertContains(german, "Sehr wenig · 10 %")
        assertContains(german, "Zuletzt geändert von Panel: Admin")
        assertContains(german, "te_world steuert die Bevölkerung")
        assertContains(german, "im Panel geändert")
        assertContains(german, "wirken aber erst, wenn die Steuerung an ist")
        assertContains(german, "Nur Owner und Admins schalten das um.")
        val elevators = perform(get("/fivem/world").param("tab", "elevators"), Locale.ENGLISH).response.contentAsString
        assertContains(elevators, "(arrival only)")
        assertContains(elevators, "· Passage")
    }

    @Test
    fun `a broken elevator comes back in the user's language`() {
        val result = perform(
            post("/fivem/world/elevators").param("name", "FIB").param("floorsJson", """[{"label":"A","x":"1","y":"2","z":""}]"""),
            Locale.ENGLISH,
        )
        assertEquals("Floor 1: fill in X, Y and Z.", result.flashMap["error"])
    }

    @Test
    fun `a refusal of te_world is translated, a text of an older te_bridge stays as it is`() {
        val actor = FiveMWorldService.Actor("Panel: Admin", "discord:1")
        `when`(service.delete("npc", 2L, actor)).thenReturn(FiveMCallResult.Rejected("not_found"))
        `when`(service.delete("blip", 1L, actor)).thenReturn(FiveMCallResult.Rejected("Eintrag weg"))
        val npc = perform(post("/fivem/world/npcs/2/delete"), Locale.GERMAN).flashMap["error"].toString()
        assertContains(npc, "Eintrag nicht gefunden")
        assertContains(perform(post("/fivem/world/blips/1/delete"), Locale.GERMAN).flashMap["error"].toString(), "Eintrag weg")
    }

    @Test
    fun `floors without a name get the default name, bad job locks name the floor`() {
        val floors = FiveMWorldService.parseFloorsJson("""[{"x":"1","y":"2","z":"3"},{"label":"Roof","x":"1","y":"2","z":"9"}]""") { "Floor $it" }
        assertEquals(listOf("Floor 1", "Roof"), floors.getOrThrow().map { it.label })
        val bad = FiveMWorldService.parseFloorsJson("""[{"x":"1","y":"2","z":"3","jobs":"po lice:x"}]""") { "Floor $it" }
        assertEquals(UiMessage("world.error.floor-jobs", "1"), (bad.exceptionOrNull() as FiveMWorldService.InvalidFloors).reason)
    }

    @Test
    fun `the log line of the population is a text in the language of the request`() {
        assertEquals(
            "Pedestrians 50%, traffic 25%, parked 10%, scenario 0% · on: boats, dispatch police",
            messages.get(population.summary(), Locale.ENGLISH),
        )
        assertEquals(
            "Fußgänger 50 %, Verkehr 25 %, geparkt 10 %, Szenario 0 %",
            messages.get(population.copy(boats = false, dispatchPolice = false).summary(), Locale.GERMAN),
        )
    }

    @Test
    fun `population control follows te_world - anything but true is off`() {
        val json = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
        assertTrue(WorldSettings.of(mapOf(WorldSettings.POPULATION_ENABLED to json.readTree("true")), emptySet()).populationEnabled)
        assertFalse(WorldSettings.of(mapOf(WorldSettings.POPULATION_ENABLED to json.readTree("\"yes\"")), emptySet()).populationEnabled)
        assertFalse(WorldSettings.of(emptyMap(), emptySet()).populationEnabled)
        // Without the table (older te_world) the page shows today's behaviour: on.
        assertTrue(WorldSettings(available = false).populationEnabled)
    }

    @Test
    fun `switching population control needs an admin`() {
        val result = perform(post("/fivem/world/population/control").param("enabled", "true"), Locale.ENGLISH)
        assertEquals("redirect:/dashboard?NoPermission", result.modelAndView?.viewName)
    }

    @Test
    fun `every blip colour has a name in every language`() {
        val missing = PanelLanguage.entries.flatMap { language ->
            BlipColors.all.map { "world.blip-colour.${it.id}" }
                .filter { source.getMessage(it, null, null, language.locale) == null }.map { "${language.tag}: $it" }
        }
        assertEquals(emptyList(), missing)
        assertTrue(BlipColors.all.isNotEmpty())
    }

    private companion object {
        const val FRAME = """<html><head th:fragment="head-admin(title)"><title th:text="${'$'}{title}"></title></head>
            <body><nav th:fragment="navbar-user(user)"></nav><footer th:fragment="footer"></footer><th:block th:fragment="scripts"></th:block></body></html>"""
    }
}
