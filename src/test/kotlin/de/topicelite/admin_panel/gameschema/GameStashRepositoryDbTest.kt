package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Stash queries and the character parts that read them (inventory, vehicles of a character) against the ESX and
 * QBCore mini schemas.
 */
@Testcontainers(disabledWithoutDocker = true)
class GameStashRepositoryDbTest {
    private val profiles = SchemaProfiles()

    private fun session(database: String, vararg layers: String): GameSession {
        val ds = GameTestDatabases.dataSource(database)
        val framework = profiles.framework(layers.first())!!
        return GameSession(GameSql.context(ds, SQLDialect.MARIADB), GameSchema(listOf(framework) + layers.drop(1).map { if (it == "test_garage") TestProfiles.garage else profiles.script(it)!! }))
    }

    private val esx get() = session("esx", "esx", "test_garage", "lb-phone", "ox_inventory")

    @Test
    fun `ESX stash search reads owner names, item counts and the shared rows`() {
        val all = StashQueries.search(esx, StashFilter(), 10, 0)!!
        assertEquals(listOf("job_stash" to "", "locker_1" to "char1:aaaa1111", "police_stash" to "", "police_stash" to "true"), all.map { it.name to it.owner })
        val locker = all.single { it.name == "locker_1" }
        assertEquals("Anna Adler", locker.ownerName)
        assertEquals(2, locker.itemCount)
        assertEquals("2026-11-30 21:00:00", locker.lastUpdated)
        assertNull(all.first { it.owner == "true" }.ownerName)

        assertEquals(4L, StashQueries.count(esx, StashFilter()))
        assertEquals(listOf("locker_1"), StashQueries.search(esx, StashFilter(link = StashLink.CHARACTER), 10, 0)!!.map { it.name })
        assertEquals(2L, StashQueries.count(esx, StashFilter(link = StashLink.SHARED)))
        assertEquals(2L, StashQueries.count(esx, StashFilter(item = "bread")))
        assertEquals(1L, StashQueries.count(esx, StashFilter(ownerName = "anna ad")))
        assertEquals(1L, StashQueries.count(esx, StashFilter(name = "job_")))
        assertEquals(0L, StashQueries.count(esx, StashFilter(name = "job%x")), "% is taken literally")
        assertEquals(listOf("locker_1"), StashQueries.ownedBy(esx, "char1:aaaa1111")!!.map { it.name })
    }

    @Test
    fun `presence counts shared and personal rows per name, find and replace work on one row`() {
        val presence = StashQueries.presence(esx, listOf("police_stash", "locker_1", "missing"))!!.associateBy { it.name }
        assertEquals(StashPresenceRow("police_stash", true, 1), presence["police_stash"])
        assertEquals(StashPresenceRow("locker_1", false, 1), presence["locker_1"])
        assertNull(presence["missing"])

        val shared = assertNotNull(StashQueries.find(esx, "job_stash", ""), "NULL owner counts as shared")
        assertEquals("[]", shared.data)
        val police = StashQueries.find(esx, "police_stash", "")!!
        assertEquals(0, StashQueries.replaceData(esx, "police_stash", "", "[\"stale\"]", "[]"), "changed in between: nothing written")
        assertEquals(1, StashQueries.replaceData(esx, "police_stash", "", police.data!!, "[]"))
        assertEquals("[]", StashQueries.find(esx, "police_stash", "")!!.data)
        assertEquals(1, StashQueries.replaceData(esx, "police_stash", "", "[]", police.data))
    }

    @Test
    fun `phone numbers are found by a digit fragment with their owner`() {
        assertEquals(listOf(GamePhone("5551234", "char1:aaaa1111")), PhoneQueries.searchByNumber(esx, "512", 10))
        assertEquals(emptyList(), PhoneQueries.searchByNumber(esx, "999", 10))
        assertEquals(listOf(GamePhone("5559876", "ABC12345")), PhoneQueries.searchByNumber(session("qbcore", "qbcore"), "987", 10), "QBCore: charinfo.phone")
    }

    @Test
    fun `character inventory, owner stash and vehicles of a character go through the mapping`() {
        val anna = CharacterId("char1:aaaa1111")
        assertEquals("[]", CharacterQueries.inventory(esx, anna))
        assertEquals("[{\"slot\":1,\"name\":\"bread\",\"count\":2},{\"slot\":2,\"name\":\"water\",\"count\":1}]", StashQueries.dataOfOwner(esx, anna.value))
        val vehicles = VehicleQueries.ownedBy(esx, anna.value)!!
        assertEquals(listOf("AB 123", "OLD 1"), vehicles.map { it.plate })
        assertEquals(listOf("sultan", "blista"), vehicles.map { it.model })
        assertEquals(listOf(1, 2), vehicles.map { it.stored })

        val qb = session("qbcore", "qbcore")
        val dora = CharacterId("ABC12345")
        assertEquals("[]", CharacterQueries.inventory(qb, dora))
        assertEquals(listOf("QB 777"), VehicleQueries.ownedBy(qb, dora.value)!!.map { it.plate })
        assertNull(StashQueries.dataOfOwner(qb, dora.value), "QBCore without an inventory profile has no stash table")
    }

    @Test
    fun `qb-inventory stashes are rows of inventories, all shared, item search on the qb JSON`() {
        val qb = session("qbcore", "qbcore", "qb_inventory")
        val all = StashQueries.search(qb, StashFilter(), 10, 0)!!
        assertEquals(listOf("police_evidence", "trunk-QB 777"), all.map { it.name })
        assertEquals(listOf("", ""), all.map { it.owner })
        assertEquals(1, all.first().itemCount)
        assertEquals(1L, StashQueries.count(qb, StashFilter(item = "bread")))
        assertEquals(0L, StashQueries.count(qb, StashFilter(link = StashLink.CHARACTER)), "no owner column")
        assertEquals(emptyList(), StashQueries.ownedBy(qb, "ABC12345"))
        val found = StashQueries.find(qb, "police_evidence", "")!!
        assertEquals(1, StashQueries.replaceData(qb, "police_evidence", "", found.data!!, "[]"))
        assertEquals(1, StashQueries.replaceData(qb, "police_evidence", "", "[]", found.data))
    }

    @Test
    fun `ESX item labels come from the items table`() {
        assertEquals("Brot", ItemQueries.labels(esx)["bread"])
        assertEquals(emptyMap(), ItemQueries.labels(session("qbcore", "qbcore")), "QBCore keeps its items in Lua")
    }

    /**
     * Qbox on MariaDB 11.5+: `players` in `utf8mb4_unicode_ci`, ox_inventory created later in the database default.
     * Here `utf8mb4_general_ci` stands in for `uca1400_ai_ci` (MariaDB 10.6 in the tests); the error is the same.
     */
    @Test
    fun `the owner join works across columns with different collations`() {
        val ds = GameTestDatabases.dataSource("mixed_collation")
        val layers = listOf(profiles.framework("qbox")!!, profiles.script("ox_inventory")!!)
        val sql = GameSql.context(ds, SQLDialect.MARIADB)
        val plain = GameSession(sql, GameSchema(layers))
        assertFailsWith<org.jooq.exception.DataAccessException>("the database refuses the plain comparison") {
            StashQueries.search(plain, StashFilter(), 10, 0)
        }
        val collations = GameDatabaseCatalogReader.fromDataSource(ds).collations()
        assertEquals("utf8mb4_general_ci", collations["ox_inventory.owner"]?.collation)
        val mixed = GameSession(sql, GameSchema(layers, collations))
        val stashes = StashQueries.search(mixed, StashFilter(), 10, 0)!!
        assertEquals("Erik Engel", stashes.single { it.owner == "QBX00001" }.ownerName)
        assertEquals(1L, StashQueries.count(mixed, StashFilter(link = StashLink.CHARACTER)))
        assertEquals(listOf("locker_qbx"), StashQueries.ownedBy(mixed, "QBX00001")!!.map { it.name })
        assertEquals("QB 900", VehicleQueries.search(mixed, null, "erik", 10, 0)!!.single().plate, "vehicle owner join as well")
    }
}
