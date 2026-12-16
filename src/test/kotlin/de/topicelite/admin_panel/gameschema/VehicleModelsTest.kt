package de.topicelite.admin_panel.gameschema

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Model hashes, naming a stored model and the hint above vehicle pages. */
class VehicleModelsTest {
    private val profiles = SchemaProfiles()

    @Test
    fun `the hash is GetHashKey of the lowercase name, unsigned`() {
        assertEquals(3078201489L, VehicleModelHash.of("adder"))
        assertEquals(VehicleModelHash.of("adder"), VehicleModelHash.of("ADDER"))
        assertEquals(448402357L, VehicleModelHash.of("cruiser"))
        assertEquals(0L, VehicleModelHash.of(""))
    }

    @Test
    fun `a stored hash reads signed or unsigned, anything else is no hash`() {
        assertEquals(3078201489L, VehicleModelHash.parse("-1216765807"))
        assertEquals(3078201489L, VehicleModelHash.parse(" 3078201489 "))
        assertNull(VehicleModelHash.parse("adder"))
        assertNull(VehicleModelHash.parse("1.5"))
        assertNull(VehicleModelHash.parse("4294967296"), "outside 32 bit")
        assertNull(VehicleModelHash.parse("-2147483649"), "outside 32 bit")
    }

    @Test
    fun `a stored model is a name, a named hash or an unknown hash`() {
        val names = mapOf(VehicleModelHash.of("adder") to "adder")
        var asked = 0
        val lookup = { asked++; names }
        assertEquals(VehicleModel("sultan", null), VehicleModel.of("sultan", lookup))
        assertEquals(0, asked, "a name needs no list")
        assertEquals(VehicleModel("adder", null), VehicleModel.of("-1216765807", lookup))
        assertEquals(VehicleModel(null, 123L), VehicleModel.of("123", lookup))
        assertEquals(VehicleModel(null, null), VehicleModel.of(" ", lookup))
        assertEquals(VehicleModel(null, null), VehicleModel.of(null, lookup))
    }

    @Test
    fun `the hint says whether the model is not mapped or only hashes are stored`() {
        val esx = GameSchema(listOf(profiles.framework("esx")!!))
        assertEquals(VehicleModelHint.Kind.HASHES, VehicleModelHint.of(esx, "main", listOf(-344943009L, null))?.kind)
        assertNull(VehicleModelHint.of(esx, "main", emptyList()))
        assertNull(VehicleModelHint.of(esx, "main", listOf(null)), "an empty model alone gets no hint")

        val unmapped = SchemaLayer("srv", "Own", LayerKind.OVERRIDE, entities = mapOf("vehicle" to EntityMapping(
            fields = mapOf("model" to FieldMapping.Absent, "modelFallback" to FieldMapping.Absent))))
        val hint = VehicleModelHint.of(GameSchema(listOf(profiles.framework("esx")!!, unmapped)), "main", listOf(null))!!
        assertEquals(VehicleModelHint.Kind.UNMAPPED, hint.kind)
        assertEquals("/settings/servers/main/database", hint.databasePath)
        assertEquals("game-schema.vehicle-model.hint.unmapped", hint.messageKey)
    }
}
