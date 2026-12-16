package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.configs.ItemManagementConfig
import de.topicelite.admin_panel.inventory.ItemFileSetting
import de.topicelite.admin_panel.inventory.ItemFileSettingRepository
import de.topicelite.admin_panel.inventory.ItemFilePaths
import de.topicelite.admin_panel.inventory.ResourceFolders
import de.topicelite.admin_panel.inventory.extensions.BasicneedsExtension
import de.topicelite.admin_panel.inventory.extensions.DevcoreNeedsExtension
import de.topicelite.admin_panel.inventory.extensions.DevcoreSmokeExtension
import de.topicelite.admin_panel.inventory.extensions.ItemCodeSetting
import de.topicelite.admin_panel.inventory.extensions.ItemCodeSettingRepository
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionDetection
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSetting
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettingRepository
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import de.topicelite.admin_panel.inventory.extensions.ItemExtensions
import de.topicelite.admin_panel.inventory.extensions.OxConsumeExtension
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.ArgumentMatchers.any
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
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Settings → Servers → Inventory: only administrators, the code switch needs the confirmation, conflicts come back. */
class ServerInventoryPageTest {
    private val administrator = WebUser(user = User(username = "Admin", discordIdLong = 1L), administratorGranted = true)
    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val servers: GameServerService = mock(GameServerService::class.java)
    private val authentication = TestingAuthenticationToken("user", "password")
    private val server = GameServer(key = "test", name = "Testserver", id = 1)

    private val repository = mock(ItemExtensionSettingRepository::class.java)
    private val codeRepository = mock(ItemCodeSettingRepository::class.java)
    private val audit = mock(PanelAuditEntryRepository::class.java)
    private val extensions = ItemExtensions(listOf(OxConsumeExtension(), BasicneedsExtension(), DevcoreNeedsExtension(), DevcoreSmokeExtension()))
    private val settings = ItemExtensionSettings(extensions, repository, codeRepository, audit)
    private val fileRepository = mock(ItemFileSettingRepository::class.java)
    private val filePaths = ItemFilePaths(ItemManagementConfig(), fileRepository, audit, ResourceFolders.NONE)

    private class FrameStubResolver : StringTemplateResolver() {
        override fun computeTemplateResource(
            configuration: IEngineConfiguration?, ownerTemplate: String?, template: String?, templateResolutionAttributes: MutableMap<String, Any>?,
        ): ITemplateResource? = if (template != "fragments/layout") null else super.computeTemplateResource(configuration, ownerTemplate, FRAME, templateResolutionAttributes)
    }

    private val mvc: MockMvc = run {
        `when`(login.getWebUser(authentication as Authentication)).thenReturn(administrator)
        `when`(servers.find(ServerKey("test"))).thenReturn(server)
        val engine = SpringTemplateEngine().apply {
            addTemplateResolver(FrameStubResolver().apply { order = 1; checkExistence = true; templateMode = TemplateMode.HTML })
            addTemplateResolver(ClassLoaderTemplateResolver().apply { order = 2; prefix = "templates/"; suffix = ".html"; characterEncoding = "UTF-8" })
            setTemplateEngineMessageSource(PanelMessageSource())
            addDialect(PanelTimeDialect())
        }
        val views = ThymeleafViewResolver().apply { templateEngine = engine; characterEncoding = "UTF-8" }
        MockMvcBuilders.standaloneSetup(
            ServerInventoryController(
                login, servers, settings, filePaths, ItemExtensionDetection(mock(GameDatabases::class.java), extensions),
                SettingsTabs(mock(ModuleService::class.java)), PanelMessages(PanelMessageSource()),
            ),
        ).setViewResolvers(views).build()
    }

    private fun perform(request: MockHttpServletRequestBuilder) =
        mvc.perform(request.principal(authentication).locale(Locale.GERMAN).requestAttr("_csrf", DefaultCsrfToken("X-CSRF", "_csrf", "token"))).andReturn()

    @Test
    fun `the page lists the extensions and the code switch`() {
        val response = perform(get("/settings/servers/test/inventory")).response
        assertEquals(200, response.status)
        val page = response.contentAsString
        assertContains(page, "esx_basicneeds")
        assertContains(page, "devcore_smoke")
        assertContains(page, "name=\"ext.ox-consume\"")
        assertContains(page, "/settings/servers/test/inventory/code")
        assertContains(page, "name=\"confirmed\"")
    }

    @Test
    fun `the page shows the file paths, buyback shops and crafting without a default`() {
        val page = perform(get("/settings/servers/test/inventory")).response.contentAsString
        assertContains(page, "name=\"file.items\"")
        assertContains(page, "placeholder=\"[ox]/ox_inventory/data/te_panel_items.lua\"")
        assertContains(page, "name=\"file.sellshops\"")
        assertContains(page, "name=\"file.crafting\"")
        assertFalse(page.contains("b" + "l_"), "no private script names on the page")
        // te_bridge has not reported the folder of ox_inventory here: the page says so, the shops hint warns
        assertContains(page, "te_bridge hat noch nicht gemeldet, wo ox_inventory")
        assertContains(page, "von Hand gepflegte Shops in dieser Datei gehen verloren")
    }

    @Test
    fun `a path is stored per server and logged, a bad one comes back`() {
        // Kotlin checks the result of save for null; a real repository returns the entity
        `when`(fileRepository.save(any(ItemFileSetting::class.java))).thenAnswer { it.arguments[0] }
        perform(post("/settings/servers/test/inventory/files").param("file.crafting", "[scripts]/my_crafting/config_recipes.lua"))
        verify(fileRepository).save(any(ItemFileSetting::class.java) ?: ItemFileSetting())
        verify(audit).save(any(PanelAuditEntry::class.java) ?: PanelAuditEntry())

        val refused = perform(post("/settings/servers/test/inventory/files").param("file.shops", "../outside.lua"))
        assertEquals(1, (refused.flashMap["errors"] as List<*>).size)
    }

    @Test
    fun `only administrators`() {
        `when`(login.getWebUser(authentication as Authentication)).thenReturn(WebUser(user = User(username = "x")))
        listOf(
            get("/settings/servers/test/inventory"),
            post("/settings/servers/test/inventory/extensions").param("ext.esx_basicneeds", "on"),
            post("/settings/servers/test/inventory/detect"),
            post("/settings/servers/test/inventory/files").param("file.items", "[ox]/x/a.lua"),
            post("/settings/servers/test/inventory/code").param("allowed", "true").param("confirmed", "true"),
        ).forEach { assertEquals("redirect:/dashboard?NoPermission", perform(it).modelAndView!!.viewName) }
        verify(codeRepository, never()).save(any(ItemCodeSetting::class.java) ?: ItemCodeSetting())
        verify(repository, never()).save(any(ItemExtensionSetting::class.java) ?: ItemExtensionSetting())
        verify(fileRepository, never()).save(any(ItemFileSetting::class.java) ?: ItemFileSetting())
    }

    @Test
    fun `switching code on needs the confirmation and is logged`() {
        val refused = perform(post("/settings/servers/test/inventory/code").param("allowed", "true"))
        assertEquals("redirect:/settings/servers/test/inventory", refused.modelAndView!!.viewName)
        assertEquals(1, (refused.flashMap["errors"] as List<*>).size)
        verify(codeRepository, never()).save(any(ItemCodeSetting::class.java) ?: ItemCodeSetting())

        perform(post("/settings/servers/test/inventory/code").param("allowed", "true").param("confirmed", "true"))
        verify(codeRepository).save(any(ItemCodeSetting::class.java) ?: ItemCodeSetting())
        verify(audit).save(any(PanelAuditEntry::class.java) ?: PanelAuditEntry())
    }

    @Test
    fun `two consumption extensions come back as an error`() {
        val result = perform(
            post("/settings/servers/test/inventory/extensions").param("ext.ox-consume", "on").param("ext.esx_basicneeds", "on"),
        )
        assertFalse((result.flashMap["errors"] as List<*>).isEmpty())
        verify(repository, never()).save(any(ItemExtensionSetting::class.java) ?: ItemExtensionSetting())
    }

    private companion object {
        const val FRAME = """<html><head th:fragment="head-admin(title)"><title th:text="${'$'}{title}"></title></head>
            <body><nav th:fragment="navbar-user(user)"></nav><footer th:fragment="footer"></footer><th:block th:fragment="scripts"></th:block></body></html>"""
    }
}
