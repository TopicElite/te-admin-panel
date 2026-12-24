package de.topicelite.admin_panel.configchannel

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.gameschema.GameTestDatabases
import de.topicelite.admin_panel.gameserver.BridgeConnection
import de.topicelite.admin_panel.gameserver.GameDatabase
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.gameserver.select
import de.topicelite.admin_panel.gameserver.update
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.junit.jupiter.api.BeforeEach
import org.mockito.Mockito
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.springframework.beans.factory.support.StaticListableBeanFactory
import org.testcontainers.junit.jupiter.Testcontainers
import java.io.File
import javax.sql.DataSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Config channel against a real MariaDB with the tables from `te_bridge/sql/config.sql` and the mailbox from
 * `te_bridge/sql/items.sql`: what a publication writes, test → live, emergency, rollback, back to the file, rights,
 * the file route and the pruning of old snapshots; blocks without a module (generic, edited as JSON) next to revisions
 * written in game.
 */
@Testcontainers(disabledWithoutDocker = true)
class ConfigChannelDbTest {
    private val test = GameServer(key = "test", name = "Test", kind = GameServerKind.TEST, id = 1)
    private val live = GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, id = 2)

    private var draft = """{"zones":[{"name":"pillbox"}]}"""
    private val block = object : ConfigBlock {
        override val resource = "te_example"
        override val name = "zones"
        override val labelKey = "config.title"
        override fun mayEdit(user: WebUser) = user.user.username != "Outsider"
        override fun draft() = draft
    }

    private val publications = mutableListOf<ConfigPublication>()
    private val publicationRepository = mock(ConfigPublicationRepository::class.java).also { repo ->
        doAnswer { inv ->
            inv.getArgument<ConfigPublication>(0).also { p -> if (p.id == null) { p.id = publications.size + 1L; publications += p } }
        }.`when`(repo).save(Mockito.any(ConfigPublication::class.java))
        doAnswer { inv -> latest(inv.getArgument(0), inv.getArgument(1)) }
            .`when`(repo).findFirstByServerIdAndBlockKeyOrderByRevisionDesc(Mockito.anyLong(), Mockito.anyString())
        doAnswer { inv ->
            publications.firstOrNull { it.serverId == inv.getArgument<Long>(0) && it.blockKey == inv.getArgument<String>(1) && it.revision == inv.getArgument<Int>(2) }
        }.`when`(repo).findByServerIdAndBlockKeyAndRevision(Mockito.anyLong(), Mockito.anyString(), Mockito.anyInt())
        doAnswer { inv ->
            publications.filter { it.serverId == inv.getArgument<Long>(0) && it.blockKey == inv.getArgument<String>(1) }.sortedByDescending { it.revision }
        }.`when`(repo).findTop20ByServerIdAndBlockKeyOrderByRevisionDesc(Mockito.anyLong(), Mockito.anyString())
    }
    private val audits = mutableListOf<PanelAuditEntry>()
    private val audit = mock(PanelAuditEntryRepository::class.java).also { repo ->
        doAnswer { inv -> inv.getArgument<PanelAuditEntry>(0).also { audits += it } }.`when`(repo).save(Mockito.any(PanelAuditEntry::class.java))
    }
    private val routeRepository = mock(ConfigRouteRepository::class.java)
    private val databases = mock(GameDatabases::class.java)
    private val roles = mock(GameServerRoles::class.java)
    private val connections = mock(GameServerConnections::class.java)
    private val notifier = ConfigNotifier(databases, connections, mock(PrimaryServer::class.java))
    private val service = ConfigPublicationService(
        publicationRepository, databases, roles, ConfigRoutes(routeRepository, audit), notifier, audit,
    )

    private val generic = GenericConfigBlocks(
        ConfigBlocks(
            StaticListableBeanFactory().apply { addBean("block", block) }.getBeanProvider(ConfigBlock::class.java),
            mock(ModuleService::class.java),
        ),
        databases,
    )
    private val hud = GenericConfigBlock("te_presets", "layouts")

    private val editor = user("Editor", test = true, live = true)
    private val tester = user("Tester", test = true, live = false)
    private val outsider = user("Outsider", test = true, live = true)
    private val admin = WebUser(user = User(username = "Admin", discordIdLong = 9L), administratorGranted = true)

    private fun user(name: String, test: Boolean, live: Boolean) = WebUser(
        user = User(username = name, discordIdLong = name.length.toLong()),
        permissions = WebUserPermissions(canTransferDeployRequestsTest = test, canTransferDeployRequestsLive = live),
    )

    private fun latest(serverId: Long, key: String) = publications.filter { it.serverId == serverId && it.blockKey == key }.maxByOrNull { it.revision }

    @BeforeEach
    fun setUp() {
        clear()
        Mockito.`when`(databases.of(test)).thenReturn(GameDatabase(test, dataSource))
        Mockito.`when`(databases.of(live)).thenReturn(GameDatabase(live, dataSource))
        Mockito.`when`(roles.server(ServerRole.WORKSHOP)).thenReturn(test)
        listOf(test, live).forEach { s ->
            Mockito.`when`(connections.bridge(s)).thenReturn(BridgeConnection("", ""))
            Mockito.`when`(routeRepository.findByServerIdAndBlockKey(s.id!!, block.key))
                .thenReturn(ConfigRoute(s.id!!, block.key, ConfigRouteKind.DATABASE))
        }
    }

    private fun <T> onDb(block: (java.sql.Connection) -> T): T = dataSource.connection.use(block)

    private fun active(): Int? = onDb { c ->
        c.select("SELECT revision FROM te_config_active WHERE resource = 'te_example' AND name = 'zones'") { rs -> if (rs.next()) rs.getInt(1) else null }
    }

    private fun mailbox(): List<String> = onDb { c ->
        c.select("SELECT payload FROM te_bridge_actions WHERE area = 'config' AND action = 'changed' ORDER BY id") { rs ->
            buildList { while (rs.next()) add(rs.getString(1)) }
        }
    }

    @Test
    fun `a test server gets the working state as revision 1 with checksum and a notice in the mailbox`() {
        val result = service.publish(test, block, null, "first", editor)
        assertTrue(result.ok, result.message.toString())
        assertEquals(1, active())
        val (data, checksum) = onDb { c ->
            c.select("SELECT data, checksum FROM te_config_snapshot WHERE revision = 1") { rs -> rs.next(); rs.getString(1) to rs.getString(2) }
        }
        assertEquals(draft, data)
        assertEquals(ConfigChannelStore.checksum(draft), checksum)
        assertEquals(64, checksum.length)
        val notice = mailbox().single()
        assertTrue(notice.contains("\"resource\":\"te_example\"") && notice.contains("\"name\":\"zones\"") && notice.contains("\"stamp\""))
        assertEquals(ConfigPublicationKind.PUBLISH, publications.single().kind)
        assertEquals(AuditKind.GAME_DATA, audits.single().kind)
        assertTrue(audits.single().newValue!!.contains("PUBLISH revision 1"))
    }

    @Test
    fun `a live server gets exactly the tested revision, not the working state`() {
        service.publish(test, block, null, null, editor)
        draft = """{"zones":[{"name":"untested"}]}"""
        val result = service.publish(live, block, null, null, editor)
        assertTrue(result.ok, result.message.toString())
        val promoted = latest(live.id!!, block.key)!!
        assertEquals(ConfigPublicationKind.PROMOTE, promoted.kind)
        assertEquals(test.id, promoted.sourceServerId)
        assertEquals(1, promoted.sourceRevision)
        assertTrue(promoted.snapshot!!.contains("pillbox"))
        assertEquals(2, promoted.revision, "one game database for both servers here: the revision follows the database")
    }

    @Test
    fun `rights - subject right and transfer right of the server kind, admins always`() {
        assertFalse(service.publish(test, block, null, null, outsider).ok, "without the subject right")
        service.publish(test, block, null, null, editor)
        assertFalse(service.publish(live, block, null, null, tester).ok, "without the live transfer right")
        assertTrue(service.publish(live, block, null, null, admin).ok)
    }

    @Test
    fun `emergency only for admins, only on live, only with a reason`() {
        assertFalse(service.emergency(live, block, "broken", editor).ok)
        assertFalse(service.emergency(test, block, "broken", admin).ok)
        assertFalse(service.emergency(live, block, " ", admin).ok)
        val result = service.emergency(live, block, "broken shop", admin)
        assertTrue(result.ok, result.message.toString())
        assertEquals(ConfigPublicationKind.EMERGENCY, latest(live.id!!, block.key)!!.kind)
        assertTrue(audits.last().newValue!!.startsWith("EMERGENCY"))
    }

    @Test
    fun `rollback publishes an old revision again, back to the file sets revision 0`() {
        service.publish(test, block, null, null, editor)
        draft = """{"zones":[]}"""
        service.publish(test, block, null, null, editor)
        val back = service.rollback(test, block, 1, editor)
        assertTrue(back.ok, back.message.toString())
        assertEquals(3, active())
        assertEquals(1, latest(test.id!!, block.key)!!.rollbackOf)
        assertTrue(latest(test.id!!, block.key)!!.snapshot!!.contains("pillbox"))

        val file = service.useFile(test, block, editor)
        assertTrue(file.ok, file.message.toString())
        assertEquals(0, active())
        assertNull(latest(test.id!!, block.key)!!.snapshot)
        assertEquals(ConfigPublicationKind.FILE, latest(test.id!!, block.key)!!.kind)
        assertEquals(4, mailbox().size)
    }

    @Test
    fun `a rollback to the revision that counts is refused and writes nothing`() {
        service.publish(test, block, null, null, editor)
        draft = """{"zones":[]}"""
        service.publish(test, block, null, null, editor)
        val same = service.rollback(test, block, 2, editor, expectedRevision = 2)
        assertFalse(same.ok)
        assertEquals("config.error.rollback-current", same.message.key)
        assertEquals(2, active())
        assertEquals(2, publications.size)
        assertEquals(2, mailbox().size)

        assertTrue(service.useFile(test, block, editor).ok)
        val file = service.rollback(test, block, 3, editor)
        assertEquals("config.error.rollback-current", file.message.key, "the file counts already")
        assertEquals(3, publications.size)
        assertTrue(service.rollback(test, block, 1, editor).ok)
    }

    @Test
    fun `the file route refuses a publication`() {
        Mockito.`when`(routeRepository.findByServerIdAndBlockKey(test.id!!, block.key)).thenReturn(null)
        assertFalse(service.publish(test, block, null, null, editor).ok)
        assertNull(active())
    }

    @Test
    fun `a draft that is no JSON object or list is refused`() {
        draft = "42"
        assertFalse(service.publish(test, block, null, null, editor).ok)
        draft = "{broken"
        assertFalse(service.publish(test, block, null, null, editor).ok)
        assertTrue(mailbox().isEmpty())
    }

    @Test
    fun `old snapshots are pruned, the one that counts stays`() {
        repeat(ConfigChannelStore.KEEP_SNAPSHOTS + 3) { service.publish(test, block, null, null, editor) }
        val revisions = onDb { c -> c.select("SELECT revision FROM te_config_snapshot ORDER BY revision") { rs -> buildList { while (rs.next()) add(rs.getInt(1)) } } }
        assertEquals(ConfigChannelStore.KEEP_SNAPSHOTS, revisions.size)
        assertEquals(ConfigChannelStore.KEEP_SNAPSHOTS + 3, revisions.last())
    }

    @Test
    fun `the state shows what the resource reported and its file`() {
        service.publish(test, block, null, null, editor)
        onDb { c ->
            c.createStatement().use { st ->
                st.execute("UPDATE te_config_active SET applied_revision = 1, applied_at = NOW() WHERE resource = 'te_example'")
                st.execute("INSERT INTO te_config_file (resource, name, data, checksum) VALUES ('te_example', 'zones', '{}', 'x')")
            }
        }
        val view = service.view(test, block)
        assertNull(view.problem)
        val state = view.state!!
        assertEquals(1, state.revision)
        assertTrue(state.inSync)
        assertEquals("{}", state.fileData)
        assertEquals(ConfigRouteKind.DATABASE, view.route)
        assertEquals(1, view.history.size)
    }

    /** What `ConfigChannel.report` of te_bridge writes. */
    private fun reported(applied: Int, problem: String): ConfigBlockState {
        onDb { c -> c.update("UPDATE te_config_active SET applied_revision = ?, applied_at = NOW(), problem = ? WHERE resource = 'te_example'", applied, problem) }
        return service.view(test, block).state!!
    }

    @Test
    fun `a revision taken without some parts lists them, a refused one its reasons`() {
        repeat(2) { service.publish(test, block, null, null, editor) }
        val partial = reported(2, "revision 2 partly taken: preset x: layout is missing\nDefault: not a table")
        assertTrue(partial.partial)
        assertFalse(partial.inSync)
        assertEquals(ConfigProblemReport(2, true, listOf("preset x: layout is missing", "Default: not a table")), partial.report)
        val refused = reported(1, "revision 2: no list")
        assertFalse(refused.partial)
        assertEquals(ConfigProblemReport(2, false, listOf("no list")), refused.report)
        // published again, the resource has not answered yet: the old report names its own revision
        val waiting = reported(1, "revision 1 partly taken: preset x")
        assertFalse(waiting.partial)
        assertEquals(1, waiting.report!!.revision)
        assertEquals(ConfigProblemReport(2, false, listOf("something else")), reported(1, "something else").report)
    }

    @Test
    fun `the notifier leaves a notice for a resource with its own settings table`() {
        val id = notifier.notify(test, "te_jobs", "settings", "Tester")
        assertTrue(id != null && id > 0)
        assertTrue(mailbox().single().contains("\"resource\":\"te_jobs\""))
    }

    /** What `publishConfig` of te_bridge writes when an admin saves a preset in game. */
    private fun savedInGame(revision: Int, data: String, author: String) = onDb { c ->
        ConfigChannelStore.writeSnapshot(c, hud.resource, hud.name, revision, data, author)
        ConfigChannelStore.activate(c, hud.resource, hud.name, revision)
    }

    private fun hudActive(): Int? = onDb { c ->
        c.select("SELECT revision FROM te_config_active WHERE resource = 'te_presets' AND name = 'layouts'") { rs -> if (rs.next()) rs.getInt(1) else null }
    }

    @Test
    fun `blocks without a module are found in the game database, a registered one is not`() {
        onDb { c ->
            c.createStatement().use { st ->
                st.execute("INSERT INTO te_config_file (resource, name, data, checksum) VALUES ('te_presets', 'layouts', '{\"presets\":[]}', 'x')")
                st.execute("INSERT INTO te_config_file (resource, name, data, checksum) VALUES ('te_example', 'zones', '{}', 'x')")
            }
        }
        assertEquals(listOf("te_presets/layouts"), generic.on(test).map { it.key })
        val nobody = WebUser(user = User(username = "Nobody", discordIdLong = 77L))
        assertTrue(generic.visibleTo(nobody, test).blocks.isEmpty(), "without any transfer right")
        assertEquals("te_presets/layouts", generic.find(editor, "te_presets/layouts", test)?.key)
        assertNull(generic.find(editor, "te_example/zones", test), "a block with a bean is never generic")
        val view = service.view(test, hud)
        assertEquals(ConfigRouteKind.DATABASE, view.route)
        assertTrue(view.generic)
        assertTrue(view.editorData!!.contains("presets"), "the editor starts from the file state")
    }

    @Test
    fun `a missing table of the channel is reported, the mailbox alone does not hide the blocks`() {
        onDb { c -> c.createStatement().use { it.execute("INSERT INTO te_config_file (resource, name, data, checksum) VALUES ('te_presets', 'layouts', '{}', 'x')") } }
        assertTrue(generic.scan(test).missingTables.isEmpty())
        renamed("te_bridge_actions") {
            val scan = generic.scan(test)
            assertEquals(listOf("te_bridge_actions"), scan.missingTables)
            assertEquals(listOf("te_presets/layouts"), scan.blocks.map { it.key })
        }
        renamed("te_config_active") {
            val scan = generic.scan(test)
            assertEquals(listOf("te_config_active"), scan.missingTables)
            assertTrue(scan.blocks.isEmpty())
            assertFalse(scan.unreachable)
        }
        assertTrue(generic.visibleTo(WebUser(user = User(username = "Nobody", discordIdLong = 77L)), test).missingTables.isEmpty())
    }

    private fun renamed(table: String, check: () -> Unit) {
        onDb { c -> c.createStatement().use { it.execute("RENAME TABLE $table TO ${table}_away") } }
        try {
            check()
        } finally {
            onDb { c -> c.createStatement().use { it.execute("RENAME TABLE ${table}_away TO $table") } }
        }
    }

    @Test
    fun `a revision saved in game shows in the history with its author and is the editor's start`() {
        savedInGame(1, """{"presets":[{"id":"race"}]}""", "Admin (3)")
        val view = service.view(test, hud)
        val entry = view.entries.single()
        assertTrue(entry.inGame)
        assertEquals("Admin (3)", entry.createdBy)
        assertEquals(1, view.currentRevision)
        assertTrue(view.editorData!!.contains("race"))

        assertTrue(service.publish(test, hud.withDraft("""{"presets":[]}"""), null, null, editor, expectedRevision = 1).ok)
        val after = service.view(test, hud)
        assertEquals(listOf(2, 1), after.entries.map { it.revision })
        assertEquals(listOf(false, true), after.entries.map { it.inGame })
    }

    @Test
    fun `a panel edit never clobbers a newer revision saved in game`() {
        savedInGame(1, """{"presets":[]}""", "Admin (3)")
        val loaded = service.view(test, hud).currentRevision
        savedInGame(2, """{"presets":[{"id":"newer"}]}""", "Admin (4)")
        val clash = service.publish(test, hud.withDraft("""{"presets":[{"id":"old"}]}"""), null, null, editor, expectedRevision = loaded)
        assertFalse(clash.ok)
        assertEquals("config.error.changed-meanwhile", clash.message.key)
        assertEquals(2, hudActive())
        assertTrue(mailbox().isEmpty())
        assertFalse(service.rollback(test, hud, 1, editor, expectedRevision = loaded).ok)
        assertTrue(service.publish(test, hud.withDraft("""{"presets":[]}"""), null, null, editor, expectedRevision = 2).ok)
        assertEquals(3, hudActive())
    }

    @Test
    fun `generic JSON is checked, live takes the revision that counts on the test server, rollback reaches a game revision`() {
        assertEquals("config.generic.error.invalid-json", service.publish(test, hud.withDraft("[1,"), null, null, editor).message.key)
        assertEquals("config.generic.error.invalid-json", service.publish(test, hud.withDraft("\"text\""), null, null, editor).message.key)
        val large = "[\"" + "x".repeat(GenericConfigBlock.MAX_EDIT_BYTES) + "\"]"
        assertEquals("config.generic.error.too-large", service.publish(test, hud.withDraft(large), null, null, editor).message.key)
        val nobody = WebUser(user = User(username = "Nobody", discordIdLong = 77L))
        assertFalse(service.publish(test, hud.withDraft("{}"), null, null, nobody).ok)

        savedInGame(1, """{"presets":[{"id":"first"}]}""", "Admin (3)")
        savedInGame(2, """{"presets":[{"id":"second"}]}""", "Admin (3)")
        val promoted = service.publish(live, hud, null, null, editor)
        assertTrue(promoted.ok, promoted.message.toString())
        val taken = promoted.publication!!
        assertEquals(2, taken.sourceRevision)
        assertTrue(taken.snapshot!!.contains("second"))

        val back = service.rollback(test, hud, 1, editor)
        assertTrue(back.ok, back.message.toString())
        assertEquals(4, hudActive())
        assertTrue(latest(test.id!!, hud.key)!!.snapshot!!.contains("first"))
        assertEquals(1, latest(test.id!!, hud.key)!!.rollbackOf)
    }

    companion object {
        private val dataSource: DataSource by lazy {
            GameTestDatabases.dataSource("te_bridge_config").also { ds ->
                repeat(2) {
                    listOf("te_bridge/sql/items.sql", "te_bridge/sql/config.sql").flatMap(::statements).forEach { sql ->
                        ds.connection.use { c -> c.createStatement().use { it.execute(sql) } }
                    }
                }
            }
        }

        /** The statements of a file the way `te_bridge/server/core/schema.lua` splits them. */
        fun statements(path: String): List<String> =
            File(path).readText().lines().filterNot { it.trimStart().startsWith("--") }.joinToString("\n")
                .split(Regex(";\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }

        fun clear() {
            dataSource.connection.use { c ->
                c.createStatement().use { st ->
                    listOf("te_config_snapshot", "te_config_active", "te_config_file", "te_bridge_actions").forEach { st.execute("DELETE FROM $it") }
                }
            }
        }
    }
}
