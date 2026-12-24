package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.i18n.UiMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Lua data blocks as JSON and back ([LuaData]), the subset te_bridge reads as well. */
class LuaDataTest {
    @Test
    fun `fields become an object with typed values`() {
        val obj = LuaData.parseFields(
            """
            consume = 0, weight = 1.0, label = 'Bröt\'chen', close = false, nothing = nil,
            client = { status = { hunger = 200000 }, prop = { pos = vec3(0.1, -0.02, 0) }, usetime = 2500 },
            list = { 'a', "b" }, [5] = 'five', ['weird key'] = true, -- comment
            """.trimIndent()
        )
        assertTrue(obj.get("consume").isIntegralNumber)
        assertTrue(obj.get("weight").isDouble)
        assertEquals("Bröt'chen", obj.get("label").asText())
        assertEquals(false, obj.get("close").asBoolean())
        assertNull(obj.get("nothing"))
        assertEquals(200000, obj.at("/client/status/hunger").asInt())
        assertTrue(LuaData.isVector(obj.at("/client/prop/pos")))
        assertEquals(-0.02, obj.at("/client/prop/pos/__vec/1").asDouble())
        assertTrue(obj.get("list").isArray)
        assertEquals("five", obj.get("5").asText())
        assertEquals(true, obj.get("weird key").asBoolean())
    }

    @Test
    fun `rendering and parsing again gives the same data`() {
        val obj = LuaData.parseFields("a = 1, b = 2.5, c = 'x\\ny', d = { vector3(1, 2, 3.5), 'z' }, ['end'] = true, e = 1.0")
        val lua = LuaData.renderFields(obj)
        assertEquals(obj, LuaData.parseFields(lua))
        assertTrue("[\"end\"] = true," in lua, lua)
        assertTrue("e = 1.0," in lua, lua)
        assertTrue("vec3(1, 2, 3.5)" in lua, lua)
    }

    @Test
    fun `code is refused with the line`() {
        val e = assertFailsWith<LuaDataException> { LuaData.parseFields("a = 1,\nb = os.execute('x')") }
        assertEquals(UiMessage("inventory.lua-data.at-line", UiMessage("inventory.lua-data.no-data", "os"), "2"), e.problem)
        assertNotNull(LuaData.problem("f = function() end"))
        assertNotNull(LuaData.problem("a = 1 .. 2"))
        assertNotNull(LuaData.problem("--[[ x ]] a = 1"))
        assertNull(LuaData.problem("a = { b = 'c' }"))
    }

    @Test
    fun `strings keep escapes and control characters`() {
        val obj = LuaData.parseFields("t = 'tab\\there', q = \"\\\"q\\\"\", n = '\\65'")
        assertEquals("tab\there", obj.get("t").asText())
        assertEquals("\"q\"", obj.get("q").asText())
        assertEquals("A", obj.get("n").asText())
        assertEquals(obj, LuaData.parseFields(LuaData.renderFields(obj)))
    }
}
