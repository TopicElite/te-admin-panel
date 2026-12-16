package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.services.fivem.VehicleStashRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Trunk and glovebox as stash rows named after the plate (`vehicleStashes`), and the JSON null of the probe. */
class VehicleStashNamesTest {
    private val profiles = SchemaProfiles()

    @Test
    fun `qb-inventory names trunk and glovebox after the plate, ox_inventory keeps the columns`() {
        val qb = GameSchema(listOf(profiles.framework("qbcore")!!, profiles.script("qb_inventory")!!))
        assertEquals(VehicleStashNames("trunk-{plate}", "glovebox-{plate}"), qb.vehicleStashes)
        assertEquals("glovebox-AB 12", qb.vehicleStashName(VehiclePart.GLOVEBOX, " AB 12 "))
        assertNull(GameSchema(listOf(profiles.framework("qbcore")!!)).vehicleStashes, "no inventory profile, no stash rows")
        val ox = GameSchema(listOf(profiles.framework("qbox")!!, profiles.script("ox_inventory")!!))
        assertNull(ox.vehicleStashName(VehiclePart.TRUNK, "AB 12"), "ox_inventory: columns of the vehicle row")
    }

    @Test
    fun `vehicleStashes survives the YAML round trip, broken templates are refused`() {
        val text = """
            key: own
            label: Own
            kind: override
            vehicleStashes: { trunk: "boot_{plate}" }
        """.trimIndent()
        val layer = SchemaYaml.read(text)
        assertEquals(VehicleStashNames(trunk = "boot_{plate}"), layer.vehicleStashes)
        assertEquals(layer.vehicleStashes, SchemaYaml.read(SchemaYaml.write(layer)).vehicleStashes)
        val broken = assertFailsWith<SchemaYamlException> { SchemaYaml.read(text.replace("boot_{plate}", "boot")) }
        assertEquals("game-schema.yaml.vehicle-stash", broken.problems.single().key)
        assertNotNull(VehicleStashNames.problem("{plate}-{plate}"))
        assertNull(VehicleStashNames.problem("trunk-{plate}"))
    }

    @Test
    fun `plate change and delete get the stash rows by name, quoted from the mapping`() {
        val qb = GameSchema(listOf(profiles.framework("qbcore")!!, profiles.script("qb_inventory")!!))
        assertEquals(
            listOf("inventories" to listOf<Any>("trunk-OLD 1"), "inventories" to listOf<Any>("glovebox-OLD 1")),
            VehicleStashRows.scopes(qb, "OLD 1").map { it.table to it.params },
        )
        assertEquals(
            listOf("UPDATE `inventories` SET `identifier` = ? WHERE `identifier` = ?" to listOf<Any>("trunk-NEW 1", "trunk-OLD 1")),
            VehicleStashRows.renames(qb, "OLD 1", "NEW 1").take(1).map { it.sql to it.params },
        )
        assertEquals(emptyList(), VehicleStashRows.scopes(GameSchema(listOf(profiles.framework("qbcore")!!)), "OLD 1"))
    }

    @Test
    fun `a JSON null under a path is empty in the probe, a plain column keeps the text`() {
        val qb = GameSchema(listOf(profiles.framework("qbcore")!!))
        val phone = qb.resolve(PhoneEntity.number)!!
        assertNull(GameSchemaProbe.cell(phone, "null"))
        assertEquals("5551234", GameSchemaProbe.cell(phone, "5551234"))
        assertEquals("null", GameSchemaProbe.cell(qb.resolve(CharacterEntity.id)!!, "null"))
    }
}
