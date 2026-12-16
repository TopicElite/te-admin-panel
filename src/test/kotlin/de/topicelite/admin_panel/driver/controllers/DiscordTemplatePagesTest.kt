package de.topicelite.admin_panel.driver.controllers

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import java.util.Locale
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.discord.templates.TemplateKinds
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.MessageTemplate
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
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
import de.topicelite.admin_panel.time.PanelTimeDialect
import org.thymeleaf.spring6.view.ThymeleafViewResolver
import org.thymeleaf.templatemode.TemplateMode
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver
import org.thymeleaf.templateresolver.StringTemplateResolver
import org.thymeleaf.templateresource.ITemplateResource
import org.springframework.web.util.HtmlUtils
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Renders the real templates of Settings → Discord → Vorlagen, with a stub for the page frame. */
class DiscordTemplatePagesTest {

    private val administrator = WebUser(user = User(username = "Admin", discordIdLong = 1L), administratorGranted = true)
    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val templates: DiscordTemplateService = mock(DiscordTemplateService::class.java)
    private val authentication = TestingAuthenticationToken("user", "password")
    private val warned = DiscordMessageKind.PLAYER_WARNED

    private class FrameStubResolver : StringTemplateResolver() {
        override fun computeTemplateResource(
            configuration: IEngineConfiguration?, ownerTemplate: String?, template: String?, templateResolutionAttributes: MutableMap<String, Any>?,
        ): ITemplateResource? = if (template != "fragments/layout") null else super.computeTemplateResource(configuration, ownerTemplate, FRAME, templateResolutionAttributes)
    }

    private val mvc: MockMvc = run {
        `when`(login.getWebUser(authentication as Authentication)).thenReturn(administrator)
        `when`(templates.language()).thenReturn(PanelLanguage.GERMAN)
        TemplateKinds.all.forEach { kind ->
            PanelLanguage.entries.forEach { language ->
                `when`(templates.template(kind, language)).thenReturn(kind.defaults(language))
                `when`(templates.sampleValues(kind, language)).thenReturn(kind.placeholders.associate { it.name to it.sample })
            }
            `when`(templates.customizedLanguages(kind)).thenReturn(emptyList())
        }
        `when`(templates.isCustomized(warned, PanelLanguage.GERMAN)).thenReturn(true)
        `when`(templates.customizedLanguages(warned)).thenReturn(listOf(PanelLanguage.GERMAN))
        val engine = SpringTemplateEngine().apply {
            addTemplateResolver(FrameStubResolver().apply { order = 1; checkExistence = true; templateMode = TemplateMode.HTML })
            addTemplateResolver(ClassLoaderTemplateResolver().apply { order = 2; prefix = "templates/"; suffix = ".html"; characterEncoding = "UTF-8" })
            // The real texts; the requests below ask for German, which the assertions are written in
            setTemplateEngineMessageSource(PanelMessageSource())
            addDialect(PanelTimeDialect())
        }
        val views = ThymeleafViewResolver().apply { templateEngine = engine; characterEncoding = "UTF-8" }
        MockMvcBuilders.standaloneSetup(
            DiscordTemplateController(
                login, templates, SettingsTabs(mock(ModuleService::class.java)), mock(DiscordGateway::class.java), PanelMessages(PanelMessageSource()),
            ),
        ).setViewResolvers(views).build()
    }

    private fun perform(request: MockHttpServletRequestBuilder) =
        mvc.perform(request.principal(authentication).locale(Locale.GERMAN).requestAttr("_csrf", DefaultCsrfToken("X-CSRF", "_csrf", "token"))).andReturn()

    private fun html(request: MockHttpServletRequestBuilder): String = perform(request).response.also { assertEquals(200, it.status) }.contentAsString

    @Test
    fun `list shows every kind with its state`() {
        val page = html(get("/settings/discord/templates"))
        TemplateKinds.all.forEach { assertContains(page, "/settings/discord/templates/${it.slug}") }
        assertContains(page, "angepasst")
        assertContains(page, "Bot und Zuordnung")
        assertContains(page, "<span lang=\"de\">Deutsch</span>")
    }

    @Test
    fun `the editor shows one language per tab, the system language by default`() {
        val german = html(get("/settings/discord/templates/${warned.slug}"))
        assertContains(german, "value=\"Spieler verwarnt\"")
        assertContains(german, "name=\"language\" value=\"de\"")
        assertContains(german, "/settings/discord/templates/${warned.slug}?lang=en")
        assertContains(german, "Discord und das Spiel bekommen die Fassung der Systemsprache (Deutsch).")
        assertContains(german, "Auf Standard zurücksetzen")

        val english = html(get("/settings/discord/templates/${warned.slug}").param("lang", "en"))
        assertContains(english, "value=\"Player warned\"")
        assertContains(english, "name=\"language\" value=\"en\"")
        assertFalse(english.contains("Auf Standard zurücksetzen"), "English is not customized")
    }

    @Test
    fun `saving and resetting go to the language of the form`() {
        `when`(templates.save(eq(warned) ?: warned, eq(PanelLanguage.ENGLISH) ?: PanelLanguage.ENGLISH, any(MessageTemplate::class.java) ?: MessageTemplate(), anyString()))
            .thenReturn(emptyList())
        val saved = perform(post("/settings/discord/templates/${warned.slug}").param("language", "en").param("title", "Warned").param("color", "#123456"))
        assertEquals("redirect:/settings/discord/templates/${warned.slug}?lang=en", saved.modelAndView!!.viewName)
        assertEquals("Vorlage „Spieler verwarnt (English)“ gespeichert.", saved.flashMap["success"])

        val reset = perform(post("/settings/discord/templates/${warned.slug}/reset").param("language", "de"))
        assertEquals("redirect:/settings/discord/templates/${warned.slug}?lang=de", reset.modelAndView!!.viewName)
        verify(templates).reset(eq(warned) ?: warned, eq(PanelLanguage.GERMAN) ?: PanelLanguage.GERMAN, anyString())
    }

    @Test
    fun `every editor renders with placeholders and sample values`() {
        TemplateKinds.all.forEach { kind ->
            val page = html(get("/settings/discord/templates/${kind.slug}"))
            assertContains(page, TestMessages.german(UiMessage(kind.labelKey)))
            if (kind is DiscordMessageKind) assertContains(page, "data-sample-values=") else assertFalse(page.contains("data-discord-preview"))
            kind.placeholders.forEach { assertContains(page, it.token) }
        }
    }

    @Test
    fun `every editor carries the allowed placeholders for the picker`() {
        TemplateKinds.all.forEach { kind ->
            val page = html(get("/settings/discord/templates/${kind.slug}"))
            val json = Regex("data-placeholders=\"([^\"]*)\"").find(page)?.groupValues?.get(1)
                ?: error("${kind.name}: no data-placeholders")
            val list: List<Map<String, String>> = jacksonObjectMapper().readValue(HtmlUtils.htmlUnescape(json))
            assertEquals(kind.placeholders.map { it.name }, list.map { it["name"] }, kind.name)
            assertEquals(kind.placeholders.map { TestMessages.german(UiMessage(it.descriptionKey)) }, list.map { it["description"] }, kind.name)
            assertFalse(page.contains("??"), "${kind.name}: missing message key")
            assertContains(page, "data-ph-insert=\"Platzhalter einfügen\"")
            assertContains(page, "/js/placeholder-picker.js")
        }
    }

    @Test
    fun `a kick reason shows only the text field`() {
        val page = html(get("/settings/discord/templates/${GameTextKind.KICK_BAN.slug}"))
        assertContains(page, "name=\"description\"")
        assertFalse(page.contains("name=\"title\""))
        assertFalse(page.contains("name=\"color\""))
    }

    @Test
    fun `rejected template comes back with its problems and the input`() {
        `when`(templates.save(eq(warned) ?: warned, eq(PanelLanguage.GERMAN) ?: PanelLanguage.GERMAN, any(MessageTemplate::class.java) ?: MessageTemplate(), anyString()))
            .thenReturn(listOf(UiMessage("template.problem.unknown-placeholders", "{nope}")))
        val result = perform(post("/settings/discord/templates/${warned.slug}").param("language", "de").param("title", "{nope}").param("color", "#123456"))
        assertEquals("redirect:/settings/discord/templates/${warned.slug}?lang=de", result.modelAndView!!.viewName)
        assertEquals(listOf("Unbekannte Platzhalter: {nope}"), result.flashMap["errors"])
        assertEquals("{nope}", (result.flashMap["template"] as MessageTemplate).title)
        assertEquals(false, (result.flashMap["template"] as MessageTemplate).footerTimestamp)
    }

    @Test
    fun `only administrators`() {
        `when`(login.getWebUser(authentication as Authentication)).thenReturn(WebUser(user = User(username = "x")))
        listOf(
            get("/settings/discord/templates"), get("/settings/discord/templates/${warned.slug}"),
            post("/settings/discord/templates/${warned.slug}").param("language", "de").param("title", "x"),
            post("/settings/discord/templates/${warned.slug}/reset").param("language", "de"),
        ).forEach { assertEquals("redirect:/dashboard?NoPermission", perform(it).modelAndView!!.viewName) }
        verify(templates, never()).reset(eq(warned) ?: warned, eq(PanelLanguage.GERMAN) ?: PanelLanguage.GERMAN, anyString())
    }

    private companion object {
        const val FRAME = """<html><head th:fragment="head-admin(title)"><title th:text="${'$'}{title}"></title></head>
            <body><nav th:fragment="navbar-user(user)"></nav><footer th:fragment="footer"></footer><th:block th:fragment="scripts"></th:block></body></html>"""
    }
}
