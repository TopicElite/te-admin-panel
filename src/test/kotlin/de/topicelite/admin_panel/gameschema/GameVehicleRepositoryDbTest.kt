package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Vehicle queries through the mapping, against the ESX (with the garage test profile) and QBCore mini schemas. */
@Testcontainers(disabledWithoutDocker = true)
class GameVehicleRepositoryDbTest {
    private val profiles = SchemaProfiles()

    private fun session(database: String, vararg layers: String): GameSession {
        val ds = GameTestDatabases.dataSource(database)
        return GameSession(
            GameSql.context(ds, SQLDialect.MARIADB),
            GameSchema(listOf(profiles.framework(layers.first())!!) + layers.drop(1).map { if (it == "test_garage") TestProfiles.garage else profiles.script(it)!! }),
        )
    }

    private val esx get() = session("esx", "esx", "test_garage", "lb-phone", "ox_inventory")

    @Test
    fun `ESX list sorts by plate, falls back to the old model column and names the owner`() {
        val all = VehicleQueries.search(esx, null, null, 10, 0)!!
        assertEquals(listOf("AB 123", "OLD 1", "POL 1"), all.map { it.plate })
        val old = all.first { it.plate == "OLD 1" }
        assertEquals("blista", old.model)
        assertEquals("Anna", old.ownerFirstName)
        assertEquals(2, old.stored)
        assertNull(all.first { it.plate == "POL 1" }.ownerFirstName)
        assertEquals(2L, VehicleQueries.count(esx, null, "anna adl"))
        assertEquals(1L, VehicleQueries.count(esx, "ab ", null))
    }

    @Test
    fun `plain ESX names the model hash from the esx_vehicleshop list and keeps an unknown hash`() {
        val all = VehicleQueries.search(session("esx", "esx", "esx_vehicleshop"), null, null, 10, 0)!!.associateBy { it.plate }
        assertEquals("SULTAN", all.getValue("AB 123").model, "unsigned hash, name as the list keeps it")
        assertEquals("blista", all.getValue("OLD 1").model, "signed hash as ESX stores it")
        assertNull(all.getValue("OLD 1").modelHash)
        assertNull(all.getValue("POL 1").model)
        assertEquals(2046537925L, all.getValue("POL 1").modelHash, "not in the list: the hash stays")

        val withoutList = VehicleQueries.find(session("esx", "esx"), "OLD 1")!!
        assertNull(withoutList.model)
        assertEquals(-344943009L, withoutList.modelHash, "the stored value, signed")
        assertEquals(mapOf(VehicleModelHash.of("blista") to "blista", VehicleModelHash.of("sultan") to "SULTAN"),
            VehicleModelQueries.byHash(session("esx", "esx", "esx_vehicleshop")))
    }

    @Test
    fun `a name column of a garage script wins over the hash`() {
        var asked = 0
        val all = VehicleQueries.search(esx, null, null, 10, 0, names = { asked++; emptyMap() })!!
        assertEquals(listOf("sultan", "blista", "police"), all.map { it.model })
        assertEquals(0, asked, "no hash on the page: the vehicle list is not read")
    }

    @Test
    fun `ESX detail joins the impound record`() {
        val old = VehicleQueries.find(esx, "OLD 1")!!
        assertEquals("Falschparken", old.impoundReason)
        assertEquals("2026-12-05 12:00:00", old.impoundReleaseAt)
        assertEquals(500L, old.impoundFee)
        assertEquals("pound", old.garage)
        assertNull(old.body)
        assertNull(VehicleQueries.find(esx, "NOPE"))
    }

    @Test
    fun `parking moves only a parked vehicle`() {
        assertEquals(0, VehicleQueries.update(esx, "POL 1", mapOf(VehicleEntity.garage to "mrpd"), whenStored = GameVehicleRepository.PARKED))
        assertEquals(1, VehicleQueries.update(esx, "POL 1", mapOf(VehicleEntity.stored to 1, VehicleEntity.garage to "mrpd")))
        assertEquals("mrpd", VehicleQueries.find(esx, "POL 1")!!.garage)
        VehicleQueries.update(esx, "POL 1", mapOf(VehicleEntity.stored to 0, VehicleEntity.garage to null))
    }

    @Test
    fun `QBCore vehicles come from player_vehicles with the citizenid as owner`() {
        val qb = session("qbcore", "qbcore")
        val adder = VehicleQueries.find(qb, "QB 777")!!
        assertEquals("ABC12345", adder.owner)
        assertEquals("Dora", adder.ownerFirstName)
        assertEquals("adder", adder.model, "QBCore keeps the spawn name")
        assertNull(adder.modelHash)
        assertEquals(1000.0, adder.body)
        assertEquals(1, adder.stored)
    }
}
