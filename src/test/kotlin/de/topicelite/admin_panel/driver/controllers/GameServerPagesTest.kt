package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.configchannel.ConfigBlock
import de.topicelite.admin_panel.configchannel.ConfigBlockState
import de.topicelite.admin_panel.configchannel.ConfigBlockView
import de.topicelite.admin_panel.configchannel.ConfigHistoryEntry
import de.topicelite.admin_panel.configchannel.ConfigPublication
import de.topicelite.admin_panel.configchannel.ConfigPublicationKind
import de.topicelite.admin_panel.configchannel.ConfigRouteKind
import de.topicelite.admin_panel.configchannel.GenericConfigBlock
import de.topicelite.admin_panel.i18n.StoredTextDialect
import de.topicelite.admin_panel.time.utcNow
import java.util.Locale
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.entities.TxAdminActionLog
import de.topicelite.admin_panel.entities.TxAdminConfigFile
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnectionCheck
import de.topicelite.admin_panel.gameserver.GameServerForm
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.gameserver.GameServerSaveResult
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.inventory.ItemRouteKind
import de.topicelite.admin_panel.inventory.ItemServerStatus
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.services.fivem.BridgeRefusalReason
import de.topicelite.admin_panel.services.fivem.BridgeRefusals
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Controller
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.thymeleaf.IEngineConfiguration
import org.thymeleaf.spring6.SpringTemplateEngine
import de.topicelite.admin_panel.time.PanelTimeDialect
import org.thymeleaf.spring6.view.ThymeleafViewResolver
import org.thymeleaf.templatemode.TemplateMode
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver
import org.thymeleaf.templateresolver.StringTemplateResolver
import org.thymeleaf.templateresource.ITemplateResource
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Renders the real templates of the server area and the txAdmin pages, with a stub for the page frame. */
class GameServerPagesTest {

    private val administrator = WebUser(user = User(username = "Admin", discordIdLong = 1L), administratorGranted = true)
    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val servers: GameServerService = mock(GameServerService::class.java)
    private val check: GameServerConnectionCheck = mock(GameServerConnectionCheck::class.java)
    private val refusals = BridgeRefusals()
    private val ssh: SshClient = mock(SshClient::class.java)
    private val authentication = TestingAuthenticationToken("user", "password")

    private val hostKey = HostKey.parseStored("ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIOMqqnkVzrm0SdG6UOoqKLsabgH5C9okWi0dh2l9GKJl").single()
    private val test = GameServer(
        key = "test", name = "Testserver", fileAccess = FileAccessType.SSH, sshHost = "192.0.2.5", sshUser = "deploy", sshKeyPath = "/ssh/key",
        resourcesPath = "/srv/fivem/resources", txAdminUrl = "http://192.0.2.5:40120", txAdminPasswordCipher = "v1:CIPHERTEXT", id = 1,
    )
    private val live = GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, primaryServer = true, id = 2)

    /** The txAdmin pages as their controllers fill them, without their services. The profile keeps it out of the context test, which scans this package. */
    @Controller
    @Profile("never")
    inner class TxAdminPages {
        private fun common(model: Model, server: GameServer) {
            model.addAttribute("webUser", administrator)
            model.addAttribute("server", server)
        }

        @GetMapping("/render/txadmin")
        fun page(model: Model, @RequestParam(defaultValue = "true") writable: Boolean): String {
            common(model, test)
            model.addAttribute("consoleWritable", writable)
            model.addAttribute("servers", listOf(live, test))
            model.addAttribute("access", TxAdminController.Access(test, true, true, true, true, true, true, true, maintenance = false, configs = true))
            model.addAttribute("live", true)
            model.addAttribute("tabs", listOf("control", "resources", "console", "logs", "configs"))
            model.addAttribute("tab", "control")
            model.addAttribute("canManageConfigs", true)
            model.addAttribute("actionLog", listOf(TxAdminActionLog(server = test, message = "gestartet")))
            return "fivem/txadmin"
        }

        /** Server choice of the items in the game database; the server kind is an enum with a label key since i18n. */
        @GetMapping("/render/items-database")
        fun itemsDatabase(model: Model): String {
            model.addAttribute("webUser", administrator)
            model.addAttribute("servers", listOf(live, test))
            model.addAttribute("selected", null)
            model.addAttribute("routeKinds", ItemRouteKind.entries)
            model.addAttribute("statuses", ItemServerStatus.entries)
            model.addAttribute("isAdmin", true)
            return "inventory/items-database"
        }

        /** Live configuration of one block on a live server, with state, emergency form and history. */
        @GetMapping("/render/live-config")
        fun liveConfig(
            model: Model,
            @RequestParam(defaultValue = "false") empty: Boolean,
            @RequestParam(defaultValue = "false") missing: Boolean,
        ): String {
            val block = object : ConfigBlock {
                override val resource = "te_example"
                override val name = "zones"
                override val labelKey = "config.title"
                override fun mayEdit(user: WebUser) = true
                override fun draft() = "{}"
            }
            model.addAttribute("webUser", administrator)
            model.addAttribute("servers", listOf(live, test))
            model.addAttribute("blocks", if (empty) emptyList() else listOf(block))
            model.addAttribute("routeKinds", ConfigRouteKind.entries)
            model.addAttribute("isAdmin", true)
            if (missing) {
                model.addAttribute("selected", live)
                model.addAttribute("channelMissing", listOf("te_config_active", "te_bridge_actions"))
            }
            if (empty) return "fivem/config"
            model.addAttribute("selected", live)
            model.addAttribute("selectedBlock", block)
            model.addAttribute("view", ConfigBlockView(
                block, ConfigRouteKind.DATABASE,
                ConfigBlockState(revision = 3, appliedRevision = 2, appliedAt = utcNow(), problem = "zone without a centre", fileUpdatedAt = utcNow()),
                null,
                listOf(
                    ConfigPublication(serverId = 2, blockKey = block.key, revision = 3, kind = ConfigPublicationKind.PROMOTE, sourceServerId = 1, sourceRevision = 2, createdBy = "Admin"),
                    ConfigPublication(serverId = 2, blockKey = block.key, revision = 2, kind = ConfigPublicationKind.ROLLBACK, rollbackOf = 1, comment = "zurück"),
                ),
            ))
            model.addAttribute("mayPublish", true)
            model.addAttribute("mayEmergency", true)
            model.addAttribute("isLive", true)
            model.addAttribute("sources", listOf(test))
            model.addAttribute("defaultSource", test)
            model.addAttribute("serverNames", mapOf(1L to "Testserver", 2L to "Live"))
            return "fivem/config"
        }

        /** A block without a module on a test server: JSON editor, a revision saved in game in the history. */
        @GetMapping("/render/generic-config")
        fun genericConfig(model: Model): String {
            val block = GenericConfigBlock("te_presets", "layouts")
            model.addAttribute("webUser", administrator)
            model.addAttribute("servers", listOf(live, test))
            model.addAttribute("blocks", listOf(block))
            model.addAttribute("routeKinds", ConfigRouteKind.entries)
            model.addAttribute("isAdmin", true)
            model.addAttribute("selected", test)
            model.addAttribute("selectedBlock", block)
            val panel = ConfigPublication(serverId = 1, blockKey = block.key, revision = 2, kind = ConfigPublicationKind.PUBLISH, createdBy = "Admin")
            model.addAttribute("view", ConfigBlockView(
                block, ConfigRouteKind.DATABASE, ConfigBlockState(revision = 2), null, listOf(panel),
                entries = listOf(ConfigHistoryEntry.of(panel), ConfigHistoryEntry(1, null, utcNow(), "Spieler (3)")),
                currentRevision = 2,
                editorData = GenericConfigBlock.pretty("""{"presets":[{"id":"race"}]}"""),
            ))
            model.addAttribute("mayPublish", true)
            model.addAttribute("mayEmergency", false)
            model.addAttribute("isLive", false)
            model.addAttribute("sources", listOf(test))
            model.addAttribute("defaultSource", test)
            model.addAttribute("serverNames", mapOf(1L to "Testserver", 2L to "Live"))
            return "fivem/config"
        }

        @GetMapping("/render/configs")
        fun list(model: Model): String {
            common(model, test)
            model.addAttribute("rows", listOf(TxAdminConfigService.ConfigRow(TxAdminConfigFile(server = test, path = "server.cfg", id = 1), 10, 1_700_000_000, emptyList(), emptyList())))
            model.addAttribute("canManage", true)
            return "fivem/txadmin-configs :: list"
        }

        @GetMapping("/render/config")
        fun editor(model: Model): String {
            val file = TxAdminConfigFile(server = live, path = "server.cfg", id = 1)
            common(model, live)
            model.addAttribute("otherServers", listOf(test))
            model.addAttribute("file", file)
            model.addAttribute("editor", TxAdminConfigService.Editor(file, false, "text", "sha", false, false, false, emptyList()))
            model.addAttribute("editorText", "text")
            model.addAttribute("canManage", false)
            model.addAttribute("groupIds", mutableSetOf<Long>())
            return "fivem/txadmin-config"
        }
    }

    private class FrameStubResolver : StringTemplateResolver() {
        override fun computeTemplateResource(
            configuration: IEngineConfiguration?, ownerTemplate: String?, template: String?, templateResolutionAttributes: MutableMap<String, Any>?,
        ): ITemplateResource? = if (template != "fragments/layout") null else super.computeTemplateResource(configuration, ownerTemplate, FRAME, templateResolutionAttributes)
    }

    private val roles: GameServerRoles = mock(GameServerRoles::class.java)

    private val mvc: MockMvc = run {
        `when`(roles.server(ServerRole.DEPLOY_TARGET)).thenReturn(live)
        `when`(login.getWebUser(authentication as org.springframework.security.core.Authentication)).thenReturn(administrator)
        `when`(servers.all()).thenReturn(listOf(live, test))
        `when`(servers.find(ServerKey("test"))).thenReturn(test)
        `when`(servers.find(ServerKey("live"))).thenReturn(live)
        val engine = SpringTemplateEngine().apply {
            addTemplateResolver(FrameStubResolver().apply { order = 1; checkExistence = true; templateMode = TemplateMode.HTML })
            addTemplateResolver(ClassLoaderTemplateResolver().apply { order = 2; prefix = "templates/"; suffix = ".html"; characterEncoding = "UTF-8" })
            // The real texts; the requests below ask for German, which the assertions are written in
            setTemplateEngineMessageSource(PanelMessageSource())
            addDialect(PanelTimeDialect())
            addDialect(StoredTextDialect(PanelMessages(PanelMessageSource())))
        }
        val views = ThymeleafViewResolver().apply { templateEngine = engine; characterEncoding = "UTF-8" }
        MockMvcBuilders.standaloneSetup(
            GameServerController(login, servers, check, ssh, SettingsTabs(mock(ModuleService::class.java)), roles, PanelMessages(PanelMessageSource()), refusals),
            TxAdminPages(),
        ).setViewResolvers(views).build()
    }

    private fun perform(request: MockHttpServletRequestBuilder) =
        mvc.perform(request.principal(authentication).locale(Locale.GERMAN).requestAttr("_csrf", DefaultCsrfToken("X-CSRF", "_csrf", "token"))).andReturn()

    private fun html(request: MockHttpServletRequestBuilder): String = perform(request).response.also { assertEquals(200, it.status) }.contentAsString

    @Test
    fun `items in the game database list the servers with their translated kind`() {
        val page = html(get("/render/items-database"))
        assertContains(page, "Live (Live-Server)")
        assertContains(page, "Testserver (Testserver)")
    }

    @Test
    fun `live configuration renders state, emergency, history and the empty page`() {
        val page = html(get("/render/live-config"))
        assertContains(page, "Live-Konfiguration")
        assertContains(page, "te_example/zones")
        assertContains(page, "zone without a centre")
        assertContains(page, "von Testserver, Revision 2")
        assertContains(page, "Rückgriff auf 1")
        assertContains(page, "/fivem/config/live/emergency")
        assertContains(page, "/fivem/config/live/rollback")
        assertContains(html(get("/render/live-config").param("empty", "true")), "Noch kein Skript-Modul nutzt den Config-Kanal")
        assertContains(page, "Notfall (nur Admins)")
        assertTrue(page.indexOf("Notfall (nur Admins)") > page.indexOf("/fivem/config/live/publish"), "emergency comes after publishing, under its own heading")
    }

    @Test
    fun `missing tables of the channel show a hint instead of the empty page`() {
        val page = html(get("/render/live-config").param("empty", "true").param("missing", "true"))
        assertContains(page, "Der Config-Kanal ist auf Live nicht eingerichtet")
        assertContains(page, "te_config_active, te_bridge_actions")
        assertFalse(page.contains("Noch kein Skript-Modul nutzt den Config-Kanal"))
    }

    @Test
    fun `a block without a module renders its JSON editor and the revision saved in game`() {
        val page = html(get("/render/generic-config"))
        assertContains(page, "Ohne Modul (te_presets/layouts)")
        assertContains(page, "name=\"data\"")
        assertContains(page, "&quot;race&quot;")
        assertContains(page, "Im Spiel gespeichert")
        assertContains(page, "Spieler (3)")
        assertContains(page, "name=\"base\" value=\"2\"")
    }

    @Test
    fun `list and empty form render`() {
        val list = html(get("/settings/servers"))
        assertContains(list, "Testserver")
        assertContains(list, "Hauptserver")
        assertContains(list, "Host-Key nicht bestätigt")
        assertContains(list, "Standard-Ziel")
        assertContains(list, "Automatisch (Live)")
        assertContains(html(get("/settings/servers/new")), "Server anlegen")
    }

    @Test
    fun `the form never contains a stored secret`() {
        test.sshHostKeys = hostKey.toString()
        val page = html(
            get("/settings/servers/test").flashAttr("checks", listOf(GameServerController.CheckResult("txAdmin", true, "Anmeldung erfolgreich.")))
                .flashAttr("scannedKeys", listOf(hostKey)).flashAttr("scannedKeysText", hostKey.toString()),
        )
        assertFalse(page.contains("CIPHERTEXT"))
        assertContains(page, "txAdmin-Passwort leeren")
        assertContains(page, hostKey.fingerprint)
        assertContains(page, "Anmeldung erfolgreich.")
        assertContains(page, "/settings/servers/test/host-key/confirm")
    }

    @Test
    fun `form fields are bound and missing ones fall back to their defaults`() {
        `when`(servers.create(any(GameServerForm::class.java) ?: GameServerForm(), anyString()))
            .thenReturn(GameServerSaveResult.Saved(test, emptyList()))
        val result = perform(
            post("/settings/servers/new").param("name", "Neu").param("kind", "LIVE").param("fileAccess", "SSH")
                .param("sshPort", "2222").param("sortOrder", "3").param("primaryServer", "true").param("txAdminPassword", "pw"),
        )
        assertEquals("redirect:/settings/servers/test", result.modelAndView!!.viewName)
        val expected = GameServerForm(
            name = "Neu", kind = GameServerKind.LIVE, fileAccess = FileAccessType.SSH, sshPort = 2222, sortOrder = 3,
            primaryServer = true, txAdminPassword = "pw",
        )
        verify(servers).create(eq(expected) ?: expected, anyString())
    }

    @Test
    fun `rejected input comes back with its problems`() {
        `when`(servers.update(anyServerKey(), any(GameServerForm::class.java) ?: GameServerForm(), anyString()))
            .thenReturn(GameServerSaveResult.Rejected(listOf(UiMessage("server.problem.name-length", 60))))
        val page = html(post("/settings/servers/test").param("name", "").param("sshHost", "eingetippt"))
        assertContains(page, TestMessages.german(UiMessage("server.problem.name-length", 60)))
        assertContains(page, "Name: 1 bis 60 Zeichen.")
        assertContains(page, "eingetippt")
    }

    @Test
    fun `only administrators`() {
        `when`(login.getWebUser(authentication as org.springframework.security.core.Authentication)).thenReturn(WebUser(user = User(username = "x")))
        listOf(
            get("/settings/servers"), get("/settings/servers/test"), post("/settings/servers/test/test"),
            post("/settings/servers/test/host-key/scan"), post("/settings/servers/test/delete").param("confirmName", "Testserver"),
            post("/settings/servers/test/clear-secret").param("secret", "TXADMIN_PASSWORD"),
            post("/settings/servers/test/bridge-key/generate"), post("/settings/servers/test/bridge/allow-sender").param("address", "172.23.0.1"),
        ).forEach { assertEquals("redirect:/dashboard?NoPermission", perform(it).modelAndView!!.viewName) }
        verify(servers, never()).delete(anyServerKey(), anyString())
    }

    @Test
    fun `a refused bridge request shows sender, reason and the allow button`() {
        refusals.refused("test", "172.23.0.1", BridgeRefusalReason.ORIGIN, "/api/fivem/server/health")
        val page = html(get("/settings/servers/test"))
        assertContains(page, "Anfragen der Bridge")
        assertContains(page, "von 172.23.0.1 (/api/fivem/server/health)")
        assertContains(page, "/settings/servers/test/bridge/allow-sender")
        assertContains(page, "Diesen Absender erlauben")
        assertContains(page, "weitere erlaubte Absender")
    }

    @Test
    fun `a generated bridge key is shown in the answer only`() {
        val key = "ab".repeat(32)
        `when`(servers.generateBridgeKey(serverKeyEq("test"), anyString())).thenReturn(key)
        assertContains(html(post("/settings/servers/test/bridge-key/generate")), "set te_bridge_key \"$key\"")
        assertFalse(html(get("/settings/servers/test")).contains(key))
    }

    @Test
    fun `allow sender hands over the address the panel refused`() {
        refusals.refused("test", "172.23.0.1", BridgeRefusalReason.ORIGIN, "/x")
        perform(post("/settings/servers/test/bridge/allow-sender").param("address", "172.23.0.1"))
        verify(servers).allowBridgeSource(serverKeyEq("test"), eq("172.23.0.1") ?: "", eq("172.23.0.1"), anyString())
    }

    @Test
    fun `deleting needs the typed name`() {
        perform(post("/settings/servers/test/delete").param("confirmName", "falsch"))
        verify(servers, never()).delete(anyServerKey(), anyString())
        perform(post("/settings/servers/test/delete").param("confirmName", "testserver"))
        verify(servers).delete(serverKeyEq("test"), anyString())
    }

    @Test
    fun `txAdmin pages render for any server`() {
        val page = html(get("/render/txadmin"))
        assertContains(page, "data-server=\"test\"")
        assertContains(page, "/fivem/txadmin?server=live")
        assertFalse(page.contains("<b>Live-Server.</b>"))
        assertContains(page, "id=\"txConsoleForm\"")
        assertFalse(page.contains("Console: Write"))
        // The panel's txAdmin account lacks console.write: input locked, hint instead
        val locked = html(get("/render/txadmin").param("writable", "false"))
        assertFalse(locked.contains("id=\"txConsoleForm\""))
        assertContains(locked, "Console: Write")
        assertContains(html(get("/render/configs")), "server.cfg")
        val editor = html(get("/render/config"))
        assertContains(editor, "<b>Live-Server.</b>")
        assertContains(editor, "<option value=\"test\"")
    }

    private companion object {
        const val FRAME = """<html><head th:fragment="head-admin(title)"><title th:text="${'$'}{title}"></title></head>
            <body><nav th:fragment="navbar-user(user)"></nav><footer th:fragment="footer"></footer><th:block th:fragment="scripts"></th:block></body></html>"""
    }
}

/** Matchers for a [ServerKey] argument: on the JVM the value class is its text, so the String matchers apply. */
private fun anyServerKey(): ServerKey {
    anyString()
    return ServerKey("any")
}

private fun serverKeyEq(key: String): ServerKey {
    eq(key)
    return ServerKey(key)
}
