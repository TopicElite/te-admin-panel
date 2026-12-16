package de.topicelite.admin_panel.gameserver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The list te_bridge sends in its health answer (`integrations`), stored as JSON and read back. */
class DetectedIntegrationsTest {
    @Test
    fun `reads the rows of the health answer and keeps them through the stored JSON`() {
        val health = listOf(
            mapOf("area" to "fuel", "side" to "client", "setting" to "auto", "mode" to "auto",
                "provider" to "ox_fuel", "resource" to "ox_fuel", "version" to "1.5.0", "fallback" to false),
            mapOf("area" to "keys", "side" to "client", "setting" to "LegacyKeys", "mode" to "fixed",
                "fallback" to false, "problem" to "LegacyKeys is not started"),
            mapOf("area" to "repair", "setting" to "auto", "mode" to "auto", "provider" to "native", "fallback" to true),
            mapOf("side" to "client"),
            "garbage",
        )
        val list = DetectedIntegrations.fromHealth(health)!!
        assertEquals(listOf("fuel", "keys", "repair"), list.map { it.area })
        assertEquals("1.5.0", list[0].version)
        assertFalse(list[0].off)
        assertTrue(list[1].off)
        assertEquals("LegacyKeys is not started", list[1].problem)
        assertTrue(list[2].fallback)

        assertEquals(list, DetectedIntegrations.read(DetectedIntegrations.write(list)))
    }

    @Test
    fun `an older bridge without the list stores nothing, unreadable JSON shows nothing`() {
        assertNull(DetectedIntegrations.fromHealth(null))
        assertNull(DetectedIntegrations.write(null))
        assertEquals(emptyList(), DetectedIntegrations.read(null))
        assertEquals(emptyList(), DetectedIntegrations.read("{not json"))
    }

    @Test
    fun `stash support comes from the functions of the inventory area`() {
        fun inventory(provider: String?, vararg functions: String) =
            DetectedIntegrations.fromHealth(listOf(mapOf("area" to "inventory", "provider" to provider,
                "functions" to functions.toList())))!!
        assertEquals(true, DetectedIntegrations.stashSupport(inventory("ox_inventory", "clearStash", "openStash", "registerStash", "getItems")))
        assertEquals(false, DetectedIntegrations.stashSupport(inventory("framework", "getItems")))
        assertEquals(false, DetectedIntegrations.stashSupport(inventory(null)))
        assertNull(DetectedIntegrations.stashSupport(inventory("ox_inventory")), "older bridge without functions")
        assertNull(DetectedIntegrations.stashSupport(emptyList()))
    }

    @Test
    fun `long texts are cut`() {
        val list = DetectedIntegrations.fromHealth(listOf(mapOf("area" to "log", "problem" to "x".repeat(500))))!!
        assertEquals(200, list.single().problem!!.length)
    }
}
