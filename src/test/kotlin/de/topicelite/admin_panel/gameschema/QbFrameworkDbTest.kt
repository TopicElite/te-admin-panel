package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * QBCore/Qbox against the QBCore mini schema: trunk and glovebox as qb-inventory rows, the status document, the
 * search by citizenid and the Qbox employments in `player_groups` (jobs only, no gangs).
 */
@Testcontainers(disabledWithoutDocker = true)
class QbFrameworkDbTest {
    private val profiles = SchemaProfiles()

    private fun session(framework: String, vararg scripts: String): GameSession {
        val ds = GameTestDatabases.dataSource("qbcore")
        val layers = listOf(profiles.framework(framework)!!) + scripts.map { profiles.script(it)!! }
        return GameSession(GameSql.context(ds, SQLDialect.MARIADB), GameSchema(layers))
    }

    @Test
    fun `qb-inventory trunk rows are read per plate, a missing glovebox row stays out`() {
        val qb = session("qbcore", "qb_inventory")
        assertEquals("trunk-QB 777", qb.schema.vehicleStashName(VehiclePart.TRUNK, "QB 777"))
        val parts = StashQueries.ofVehicles(qb, listOf("QB 777", "NONE 1"))
        assertEquals(setOf("QB 777"), parts.keys)
        assertEquals(setOf(VehiclePart.TRUNK), parts["QB 777"]!!.keys)
        assertTrue(parts["QB 777"]!![VehiclePart.TRUNK]!!.contains("\"water\""))
        assertEquals(emptyMap(), StashQueries.ofVehicles(session("qbcore"), listOf("QB 777")), "without qb-inventory no stash table")
    }

    @Test
    fun `status document and the character key search work on QBCore`() {
        val qb = session("qbcore")
        val dora = CharacterId("ABC12345")
        assertEquals("{\"isdead\":false,\"inlaststand\":true,\"armor\":20}", CharacterQueries.metadata(qb, listOf(dora))!![dora.value])
        assertEquals(1L, CharacterQueries.count(qb, CharacterFilter(licenseHash = "abc123")), "citizenid, any case")
        assertEquals(1L, CharacterQueries.count(qb, CharacterFilter(licenseHash = "cccc3333")), "license column")
        assertEquals(0L, CharacterQueries.count(qb, CharacterFilter(licenseHash = "zzz")))
    }

    @Test
    fun `Qbox employments come from player_groups without the gangs`() {
        val qbox = session("qbox")
        assertTrue(EmploymentQueries.mapped(qbox.schema))
        val jobs = EmploymentQueries.ofCharacters(qbox, listOf("ABC12345"))!!
        assertEquals(listOf("police" to 1, "taxi" to 0), jobs.map { it.job to it.grade }.sortedBy { it.first })
        assertEquals(listOf("ABC12345"), EmploymentQueries.ofJobs(qbox, listOf("taxi", "ballas"))!!.map { it.characterId })
        assertNull(EmploymentQueries.ofCharacters(session("qbcore"), listOf("ABC12345")), "QBCore maps no employments")
    }
}
