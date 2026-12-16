package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.time.PanelTimeDialect
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.stereotype.Controller
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.thymeleaf.IEngineConfiguration
import org.thymeleaf.spring6.SpringTemplateEngine
import org.thymeleaf.spring6.view.ThymeleafViewResolver
import org.thymeleaf.templatemode.TemplateMode
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver
import org.thymeleaf.templateresolver.StringTemplateResolver
import org.thymeleaf.templateresource.ITemplateResource
import java.time.LocalDateTime
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The import preview page (scenario finds NAM-012 to NAM-014): shortened identifiers, the prefix default, an empty source. */
class ImportPreviewPageTest {

    private class FrameStubResolver : StringTemplateResolver() {
        override fun computeTemplateResource(
            configuration: IEngineConfiguration?, ownerTemplate: String?, template: String?, templateResolutionAttributes: MutableMap<String, Any>?,
        ): ITemplateResource? = if (template != "fragments/layout") null else super.computeTemplateResource(configuration, ownerTemplate, FRAME, templateResolutionAttributes)
    }

    @Controller
    class PreviewPage(private val records: List<ImportRecord>) {
        @GetMapping("/preview")
        fun page(model: Model): String {
            val options = ImportOptions(kinds = records.map { it.kind }.toSet(), reasonPrefix = ImportSource.DISCORD.defaultPrefix)
            model.addAttribute("webUser", WebUser(user = User(username = "Owner", discordIdLong = 1L)))
            model.addAttribute("token", "t1")
            model.addAttribute("staged", ImportStaging.Staged("t1", ImportSource.DISCORD, "Test", 1L, LocalDateTime.of(2026, 12, 15, 10, 0)))
            model.addAttribute("available", records.map { it.kind }.distinct())
            model.addAttribute("options", options)
            model.addAttribute("selectedKinds", options.kinds.map { it.name })
            model.addAttribute("preview", ImportPlanner(IdentityIndex(), KnownEntries(), LocalDateTime.of(2026, 12, 15, 10, 0)).preview(records, options))
            model.addAttribute("outcomes", RecordOutcome.entries)
            model.addAttribute("issuers", emptyList<Any>())
            model.addAttribute("running", null)
            return "import/preview"
        }
    }

    private fun mvc(records: List<ImportRecord>): MockMvc {
        val engine = SpringTemplateEngine().apply {
            addTemplateResolver(FrameStubResolver().apply { order = 1; checkExistence = true; templateMode = TemplateMode.HTML })
            addTemplateResolver(ClassLoaderTemplateResolver().apply { order = 2; prefix = "templates/"; suffix = ".html"; characterEncoding = "UTF-8" })
            setTemplateEngineMessageSource(PanelMessageSource())
            addDialect(PanelTimeDialect())
        }
        val views = ThymeleafViewResolver().apply { templateEngine = engine; characterEncoding = "UTF-8" }
        return MockMvcBuilders.standaloneSetup(PreviewPage(records)).setViewResolvers(views).build()
    }

    private fun render(records: List<ImportRecord>): String {
        val response = mvc(records).perform(
            get("/preview").locale(Locale.GERMAN).requestAttr("_csrf", DefaultCsrfToken("X-CSRF", "_csrf", "token")),
        ).andReturn().response
        assertEquals(200, response.status)
        return response.contentAsString
    }

    @Test
    fun `an empty source says so and cannot be started`() {
        val page = render(emptyList())
        assertContains(page, "Die Quelle enthält keine Einträge")
        assertFalse(page.contains("im-label\">Inhalte<"), "no empty list of contents")
        assertTrue(Regex("<button type=\"submit\" class=\"btn btn-primary\"[^>]*disabled").containsMatchIn(page), "start is disabled")
    }

    @Test
    fun `a shortened identifier list says how many are left out, the prefix field names its default`() {
        val player = ImportRecord(
            ImportKind.PLAYER, "player:x", listOf("license:abc", "xbl:1", "live:2", "fivem:3", "discord:100000000000000009"),
            playerName = "Mira",
        )
        val page = render(listOf(player))
        assertContains(page, "discord:100000000000000009, license:abc, xbl:1")
        assertContains(page, "+2 weitere")
        assertContains(page, "Vorgabe: [Import Discord]")
    }

    private companion object {
        const val FRAME = """<html><head th:fragment="head-users(title)"><title th:text="${'$'}{title}"></title></head>
            <body><nav th:fragment="navbar-user(user)"></nav><footer th:fragment="footer"></footer><th:block th:fragment="scripts"></th:block></body></html>"""
    }
}
