package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.configchannel.ConfigNotifier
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
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.select
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.junit.jupiter.api.BeforeEach
import org.mockito.Mockito
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.testcontainers.junit.jupiter.Testcontainers
import java.io.File
import java.math.BigDecimal
import javax.sql.DataSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The price catalogue against a real MariaDB with the tables of te_economy: what a change
 * writes (value, history rows, state), refusals without writing, reset, multiplier, rollback across a change made in
 * game, and the refusal across a gap in the history.
 */
@Testcontainers(disabledWithoutDocker = true)
class EconomyCatalogDbTest {
    private val server = GameServer(key = "main", name = "Main", kind = GameServerKind.LIVE, id = 1)
    private val databases = mock(GameDatabases::class.java)
    private val connections = mock(GameServerConnections::class.java)
    private val primary = mock(PrimaryServer::class.java)
    private val audits = mutableListOf<PanelAuditEntry>()
    private val audit = mock(PanelAuditEntryRepository::class.java).also { repo ->
        doAnswer { inv -> inv.getArgument<PanelAuditEntry>(0).also { audits += it } }.`when`(repo).save(Mockito.any(PanelAuditEntry::class.java))
    }
    private val service = EconomyCatalogService(
        databases, mock(GameServerService::class.java), primary, ConfigNotifier(databases, connections, primary), audit,
    )

    private val editor = WebUser(user = User(username = "Editor", discordIdLong = 1L), permissions = WebUserPermissions().apply {
        moduleRights = mutableSetOf(EconomyModule.VIEW, EconomyModule.EDIT)
    })
    private val viewer = WebUser(user = User(username = "Viewer", discordIdLong = 2L), permissions = WebUserPermissions().apply {
        moduleRights = mutableSetOf(EconomyModule.VIEW)
    })

    private fun d(v: String) = BigDecimal(v)

    @BeforeEach
    fun setUp() {
        clear()
        Mockito.`when`(databases.of(server)).thenReturn(GameDatabase(server, dataSource))
        Mockito.`when`(connections.bridge(server)).thenReturn(BridgeConnection("", ""))
        onDb { c ->
            c.createStatement().use { st ->
                st.execute("INSERT INTO te_economy_category (`key`, label, revision) VALUES ('workshop', 'workshop', 0)")
                st.execute(
                    "INSERT INTO te_economy_seed (`key`, category, label, base_value, unit, min_value, max_value, resource) VALUES " +
                        "('workshop.repair', 'workshop', 'Repair', 100, 'usd', 0, 1000, 'te_mechanic'), " +
                        "('fee.impound', 'fee', 'Impound', 500, 'usd', 0, NULL, 'te_garage')"
                )
            }
        }
    }

    private fun <T> onDb(block: (java.sql.Connection) -> T): T = dataSource.connection.use(block)

    private fun revision(): Int = onDb { c -> c.select("SELECT revision FROM te_economy_state WHERE id = 1") { rs -> rs.next(); rs.getInt(1) } }

    private fun price(key: String): BigDecimal? = onDb { c ->
        c.select("SELECT base_value FROM te_economy_item WHERE `key` = ?", key) { rs -> if (rs.next()) rs.getBigDecimal(1) else null }
    }

    private fun multiplier(): BigDecimal = onDb { c ->
        c.select("SELECT multiplier FROM te_economy_category WHERE `key` = 'workshop'") { rs -> rs.next(); rs.getBigDecimal(1) }
    }

    private fun same(expected: String, actual: BigDecimal?) = assertEquals(0, d(expected).compareTo(actual), "$expected != $actual")

    @Test
    fun `a price is a new revision with author, comment, history row and the state`() {
        val result = service.setPrice(server, "workshop.repair", "150", "cheaper parts", editor)
        assertTrue(result.ok, result.message.key)
        assertEquals(1, revision())
        same("150", price("workshop.repair"))
        val (author, comment) = onDb { c ->
            c.select("SELECT applied_by, comment FROM te_economy_revision WHERE revision = 1") { rs -> rs.next(); rs.getString(1) to rs.getString(2) }
        }
        assertEquals("panel:Editor", author)
        assertEquals("cheaper parts", comment)
        val change = onDb { c -> EconomyRevisions.changesAfter(c, 0) }.single()
        assertEquals(EconomyChange.Kind.PRICE, change.change.kind)
        assertNull(change.change.oldValue)
        same("150", change.change.newValue)
        assertEquals(AuditKind.GAME_DATA, audits.single().kind)
        assertEquals("economy:main:price:workshop.repair", audits.single().subject)
    }

    @Test
    fun `refused changes write nothing`() {
        assertEquals("economy.error.range", service.setPrice(server, "workshop.repair", "5000", "too much", editor).message.key)
        assertEquals("economy.error.comment", service.setPrice(server, "workshop.repair", "150", "", editor).message.key)
        assertEquals("economy.error.no-right", service.setPrice(server, "workshop.repair", "150", "no right", viewer).message.key)
        assertEquals("economy.error.no-entry", service.setPrice(server, "workshop.unknown", "150", "unknown key", editor).message.key)
        assertEquals(0, revision())
        assertNull(price("workshop.repair"))
        assertTrue(audits.isEmpty())
    }

    @Test
    fun `a price of a seed without a category row creates the category like te_economy`() {
        assertTrue(service.setPrice(server, "fee.impound", "800", "impound fee up", editor).ok)
        val category = onDb { c -> EconomyStore.category(c, "fee") }!!
        same("1", category.multiplier)
    }

    @Test
    fun `reset drops the own price and records the seed as the new value`() {
        service.setPrice(server, "workshop.repair", "150", "cheaper parts", editor)
        val result = service.resetPrice(server, "workshop.repair", "back to the script", editor)
        assertTrue(result.ok, result.message.key)
        assertNull(price("workshop.repair"))
        val last = onDb { c -> EconomyRevisions.changesAfter(c, 1) }.single().change
        same("150", last.oldValue)
        assertNull(last.newValue)
        assertEquals("economy.error.no-own-price", service.resetPrice(server, "workshop.repair", "again", editor).message.key)
    }

    @Test
    fun `a multiplier must stay inside its range`() {
        assertTrue(service.setMultiplier(server, "workshop", "1.5", "busy week", editor).ok)
        same("1.5", multiplier())
        assertFalse(service.setMultiplier(server, "workshop", "9", "far too much", editor).ok)
        same("1.5", multiplier())
    }

    @Test
    fun `a rollback restores every value of the target, also one changed in game`() {
        service.setPrice(server, "workshop.repair", "150", "first", editor)
        service.setMultiplier(server, "workshop", "2", "second", editor)
        inGame("workshop.repair", d("150"), d("300"))
        val result = service.rollback(server, 1, "back to the first", editor)
        assertTrue(result.ok, result.message.key)
        assertEquals(4, revision())
        same("150", price("workshop.repair"))
        same("1", multiplier())
        val rollbackOf = onDb { c -> c.select("SELECT rollback_of FROM te_economy_revision WHERE revision = 4") { rs -> rs.next(); rs.getInt(1) } }
        assertEquals(1, rollbackOf)
        assertEquals(2, onDb { c -> EconomyRevisions.changesAfter(c, 3) }.size)

        assertTrue(service.rollback(server, 0, "all the way back", editor).ok)
        assertNull(price("workshop.repair"))
    }

    @Test
    fun `a rollback across a revision without history is refused`() {
        service.setPrice(server, "workshop.repair", "150", "first", editor)
        onDb { c -> c.createStatement().use { it.execute("UPDATE te_economy_state SET revision = revision + 1 WHERE id = 1") } }
        service.setPrice(server, "workshop.repair", "200", "third", editor)
        assertEquals("economy.error.history-gap", service.rollback(server, 1, "across the gap", editor).message.key)
        same("200", price("workshop.repair"))
    }

    @Test
    fun `a rollback to a revision that does not exist says so and writes nothing`() {
        service.setPrice(server, "workshop.repair", "150", "first", editor)
        assertEquals("economy.error.no-revision", service.rollback(server, 99, "too far", editor).message.key)
        assertEquals("economy.error.already-current", service.rollback(server, 1, "the same", editor).message.key)
        assertEquals(1, revision())
    }

    @Test
    fun `a price changed since the page was loaded is refused with the value of today`() {
        service.setPrice(server, "workshop.repair", "150", "first change", editor)
        service.setPrice(server, "workshop.repair", "300", "changed in game", editor)
        val stale = service.setPrice(server, "workshop.repair", "111", "old page", editor, base = 1)
        assertFalse(stale.ok)
        assertTrue(stale.stale)
        assertEquals("economy.error.entry-changed", stale.message.key)
        assertEquals(listOf("workshop.repair", "300", "2", "panel:Editor"), stale.message.args)
        assertEquals("economy.error.entry-changed", service.resetPrice(server, "workshop.repair", "old page", editor, base = 1).message.key)
        same("300", price("workshop.repair"))
        assertEquals(2, revision())
        assertTrue(service.setPrice(server, "workshop.repair", "111", "seen and meant", editor, base = 2).ok)
        same("111", price("workshop.repair"))
    }

    @Test
    fun `a price dropped since the page was loaded is refused with the start value`() {
        service.setPrice(server, "workshop.repair", "150", "first change", editor)
        service.resetPrice(server, "workshop.repair", "back in game", editor)
        val stale = service.resetPrice(server, "workshop.repair", "old page", editor, base = 1)
        assertEquals("economy.error.entry-changed", stale.message.key)
        assertEquals("100", stale.message.args[1])
    }

    @Test
    fun `changes of other entries do not matter`() {
        service.setPrice(server, "fee.impound", "800", "impound fee up", editor)
        service.setMultiplier(server, "workshop", "1.2", "busy week", editor)
        assertTrue(service.setPrice(server, "workshop.repair", "111", "other entry", editor, base = 0).ok)
        assertTrue(service.setMultiplier(server, "fee", "1.5", "other category", editor, base = 0).ok)
    }

    @Test
    fun `a multiplier changed since the page was loaded is refused`() {
        service.setMultiplier(server, "workshop", "1.5", "busy week", editor)
        val stale = service.setMultiplier(server, "workshop", "1.1", "old page", editor, base = 0)
        assertEquals("economy.error.entry-changed", stale.message.key)
        assertEquals("1.5", stale.message.args[1])
        same("1.5", multiplier())
    }

    @Test
    fun `a rollback is refused after any newer revision, it would take that back unseen`() {
        service.setPrice(server, "workshop.repair", "150", "first change", editor)
        service.setPrice(server, "workshop.repair", "200", "second change", editor)
        service.setPrice(server, "fee.impound", "800", "changed in game", editor)
        val stale = service.rollback(server, 1, "old page", editor, base = 2)
        assertEquals("economy.error.rollback-meanwhile", stale.message.key)
        assertTrue(stale.stale)
        assertEquals(3, revision())
        assertTrue(service.rollback(server, 1, "seen and meant", editor, base = 3).ok)
    }

    @Test
    fun `a revision number another writer took is refused as changed meanwhile`() {
        onDb { c -> EconomyRevisions.record(c, 1, "console", "written meanwhile", emptyList()) }
        assertEquals("economy.error.changed-meanwhile", service.setPrice(server, "workshop.repair", "150", "too late", editor).message.key)
        assertNull(price("workshop.repair"))
        assertEquals(0, revision())
        assertTrue(audits.isEmpty())
    }

    @Test
    fun `the view joins prices and seeds with the effective price`() {
        service.setMultiplier(server, "workshop", "1.5", "busy week", editor)
        val view = service.view(server)
        assertNull(view.problem)
        val repair = view.catalog!!.entries.first { it.key == "workshop.repair" }
        assertFalse(repair.ownPrice)
        same("150", repair.effective)
        assertEquals(1, view.revisions.size)
    }

    /** A change the way the in-game menu writes it: value, history rows and state in one go. */
    private fun inGame(key: String, old: BigDecimal, new: BigDecimal) = onDb { c ->
        val next = revision() + 1
        c.prepareStatement("UPDATE te_economy_item SET base_value = ?, revision = ? WHERE `key` = ?").use { it.setBigDecimal(1, new); it.setInt(2, next); it.setString(3, key); it.executeUpdate() }
        EconomyRevisions.record(c, next, "player:Tester", "set in game", listOf(EconomyChange.price(key, old, new)))
        c.prepareStatement("UPDATE te_economy_state SET revision = ? WHERE id = 1").use { it.setInt(1, next); it.executeUpdate() }
    }

    companion object {
        /** Copy of `te_economy/sql/te_economy.sql`: the resource lives in another repository (EconomySchemaCopyTest). */
        const val SCHEMA = "script-modules/economy/src/test/resources/te_economy/te_economy.sql"

        private val dataSource: DataSource by lazy {
            GameTestDatabases.dataSource("te_economy_catalog").also { ds ->
                repeat(2) { statements(SCHEMA).forEach { sql -> ds.connection.use { c -> c.createStatement().use { it.execute(sql) } } } }
            }
        }

        /** The statements of the file the way `te_economy/server/schema.lua` splits them: comments out, then at `;`. */
        fun statements(path: String): List<String> =
            File(path).readText().replace(Regex("--[^\n]*"), "").split(";").map { it.trim() }.filter { it.isNotEmpty() }

        fun clear() {
            dataSource.connection.use { c ->
                c.createStatement().use { st ->
                    listOf("te_economy_change", "te_economy_revision", "te_economy_item", "te_economy_seed", "te_economy_category").forEach { st.execute("DELETE FROM $it") }
                    st.execute("UPDATE te_economy_state SET revision = 0, applied_at = NULL, applied_by = NULL, comment = NULL WHERE id = 1")
                }
            }
        }
    }
}
