package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.services.fivem.LuaSyntaxException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Raw Lua split into data fields (go everywhere) and code fields (only with „Raw-Lua mit Code erlauben“). */
class ItemRawLuaTest {
    @Test
    fun `data and code are split per top-level field`() {
        val raw = ItemRawLua.split(
            "consume = 0,\nclient = { usetime = 2500, export = 'x.y' },\nbuttons = { { label = 'A', action = function() end } },\nserver = { test = GetHashKey('a') },"
        )
        assertTrue(raw.hasCode)
        assertEquals(listOf("buttons", "server"), raw.codeKeys)
        assertEquals(0, raw.data.get("consume").asInt())
        assertEquals("x.y", raw.data.at("/client/export").asText())
        assertFalse(raw.data.has("buttons"))
        assertEquals(
            "buttons = { { label = 'A', action = function() end } },\nserver = { test = GetHashKey('a') },",
            raw.codeSource,
        )
    }

    @Test
    fun `plain data has no code`() {
        val raw = ItemRawLua.split("weight = 5, stack = false")
        assertFalse(raw.hasCode)
        assertNull(raw.codeSource)
        assertEquals(listOf("weight = 5", "stack = false"), raw.dataSources)
        assertTrue(ItemRawLua.split(null).data.isEmpty)
        assertTrue(ItemRawLua.split("  ").dataSources.isEmpty())
    }

    @Test
    fun `invalid Lua throws`() {
        assertFailsWith<LuaSyntaxException> { ItemRawLua.split("buttons = { function( }") }
    }
}
