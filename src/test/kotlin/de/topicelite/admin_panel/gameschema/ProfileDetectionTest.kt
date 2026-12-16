package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.gameserver.RunningResources
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A profile counts as present when te_bridge reports one of its resources as started; the tables only check it.
 * Without a report (or without a resource in the profile) the tables are the guess (`docs/game-database.md`).
 */
class ProfileDetectionTest {
    private val garage = SchemaLayer(
        key = "garage", label = "Garage", kind = LayerKind.SCRIPT,
        resources = listOf("my_garage", "my-garage"), detect = listOf("owned_vehicles.garage_id", "impound_records"),
    )
    private val tablesOnly = SchemaLayer(key = "tables", label = "Tables", kind = LayerKind.SCRIPT, detect = listOf("impound_records"))
    private val withTables = GameDatabaseCatalog(
        listOf(
            CatalogColumn("owned_vehicles", "garage_id", "varchar", 60),
            CatalogColumn("impound_records", "plate", "varchar", 8),
        ),
    )
    private val withoutTables = GameDatabaseCatalog(listOf(CatalogColumn("owned_vehicles", "plate", "varchar", 8)))

    @Test
    fun `a running resource with its tables is present`() {
        val d = ProfileDetection.of(garage, setOf("my-garage", "oxmysql"), withTables)
        assertEquals(true, d.running)
        assertEquals(listOf("my-garage"), d.runningResources)
        assertTrue(d.present)
        assertFalse(d.guessed || d.tablesMissing || d.notReported)
    }

    @Test
    fun `tables without the resource are not enough once te_bridge reported`() {
        val d = ProfileDetection.of(garage, setOf("oxmysql"), withTables)
        assertFalse(d.present)
        assertTrue(d.notReported)
    }

    @Test
    fun `a running resource without its tables is present and warned about`() {
        val d = ProfileDetection.of(garage, setOf("my_garage"), withoutTables)
        assertTrue(d.present)
        assertTrue(d.tablesMissing)
        assertEquals(listOf("owned_vehicles.garage_id", "impound_records"), d.missing)
    }

    @Test
    fun `without a report the tables are a guess`() {
        val d = ProfileDetection.of(garage, null, withTables)
        assertNull(d.running)
        assertTrue(d.present && d.guessed)
        assertFalse(ProfileDetection.of(garage, null, withoutTables).present)
    }

    @Test
    fun `a profile without resources stays a guess from the tables`() {
        val d = ProfileDetection.of(tablesOnly, setOf("oxmysql"), withTables)
        assertTrue(d.present && d.guessed)
    }

    @Test
    fun `without a database nothing is known about the tables`() {
        val d = ProfileDetection.of(garage, setOf("my_garage"), null)
        assertNull(d.tablesMatch)
        assertTrue(d.present)
    }

    @Test
    fun `the health answer of te_bridge becomes the stored list`() {
        val list = RunningResources.fromHealth(
            listOf(mapOf("name" to "qb-core", "version" to "1.3.0"), mapOf("name" to "bad name;"), mapOf("name" to "qb-core"), "x"),
        )
        assertEquals(listOf("qb-core"), list?.map { it.name })
        assertEquals("1.3.0", RunningResources.read(RunningResources.write(list))?.single()?.version)
        assertNull(RunningResources.fromHealth(null), "an older bridge sends no list")
    }
}
