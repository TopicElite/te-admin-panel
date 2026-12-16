package de.topicelite.admin_panel.services.fivem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The syntax check of raw Lua on save ([LuaSyntax]): Lua 5.4 plus the CfxLua additions, never runs anything. */
class LuaSyntaxTest {
    @Test
    fun `fields with functions, calls and data are valid`() {
        val text = """
            -- a comment
            client = { export = 'radio.use', anim = { dict = "a", clip = 'b' } },
            buttons = {
                { label = 'An', action = function(slot)
                    local ok, err = pcall(function() return exports.radio:open(slot) end)
                    if not ok then print(("failed: %s"):format(err)) end
                    for i = 1, 3 do if i == 2 then break end end
                end },
            },
            server = { export = 'radio.server' };
            'positional', hash = `radio_hash`, pos = vec3(1.0, 2, -3),
            weight = 2 ^ 3 // 1 + #'abc',
            note = [==[long ]] string]==],
        """.trimIndent()
        assertNull(LuaSyntax.problem(text))
        val keys = LuaSyntax.fields(text).map { it.key }
        assertEquals(listOf("client", "buttons", "server", null, "hash", "pos", "weight", "note"), keys)
    }

    @Test
    fun `CfxLua compound assignment and safe navigation are accepted`() {
        assertNull(LuaSyntax.problem("action = function(a) a += 1; local x = a?.b?.c; return x end,"))
    }

    @Test
    fun `broken Lua names the line`() {
        val problem = assertNotNull(LuaSyntax.problem("weight = 1,\nbuttons = { function( },"))
        assertEquals(2, problem.line)
        assertNotNull(LuaSyntax.problem("action = function() end end,"))
        assertNotNull(LuaSyntax.problem("label = 'open"))
        assertNotNull(LuaSyntax.problem("x = function() break end,"), "break outside a loop")
        assertNotNull(LuaSyntax.problem("x = [[never closed"))
    }

    @Test
    fun `a statement is not a field of the item table`() {
        assertNotNull(LuaSyntax.problem("weight = 1 if true then end"))
        assertFailsWith<LuaSyntaxException> { LuaSyntax.checkFields("local x = 1") }
    }

    @Test
    fun `deep nesting is refused instead of overflowing the stack`() {
        assertNotNull(LuaSyntax.problem("x = " + "{".repeat(500) + "}".repeat(500)))
    }

    @Test
    fun `field sources keep their original text`() {
        val fields = LuaSyntax.fields("a = function() return 1 end,\n  b = { 1, 2 } ,")
        assertEquals("a = function() return 1 end", fields[0].source)
        assertEquals("b = { 1, 2 }", fields[1].source)
    }
}
