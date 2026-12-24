package de.topicelite.admin_panel.services.update

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResourceUpdatePlanTest {
    private val rules = KeepRules("te_staff")

    private fun plan(new: Map<String, String>, old: Map<String, String>?, current: Map<String, String>, keep: KeepRules = rules) =
        ResourceUpdatePlan.of(new, old, current, keep)

    private fun ResourceUpdatePlan.action(path: String) = files.firstOrNull { it.path == path }?.action

    @Test
    fun `each case of the table`() {
        val old = mapOf("a.lua" to "1", "b.lua" to "1", "gone.lua" to "1", "gone-changed.lua" to "1", "changed.lua" to "1")
        val new = mapOf("a.lua" to "2", "b.lua" to "1", "changed.lua" to "2", "added.lua" to "1", "own-now-shipped.lua" to "9")
        val current = mapOf(
            "a.lua" to "1", "b.lua" to "1", "gone.lua" to "1", "gone-changed.lua" to "x", "changed.lua" to "x",
            "own.lua" to "o", "own-now-shipped.lua" to "o",
        )
        val p = plan(new, old, current)
        assertEquals(FileAction.REPLACE, p.action("a.lua"))
        assertEquals(FileAction.UNCHANGED, p.action("b.lua"))
        assertEquals(FileAction.CONFLICT, p.action("changed.lua"))
        assertEquals(FileAction.CREATE, p.action("added.lua"))
        assertEquals(FileAction.DELETE, p.action("gone.lua"))
        assertEquals(FileAction.KEEP_CHANGED, p.action("gone-changed.lua"))
        assertEquals(FileAction.CONFLICT, p.action("own-now-shipped.lua"))
        assertNull(p.action("own.lua"), "operator files are not listed")
        assertEquals(1, p.operatorFiles)
    }

    @Test
    fun `a conflict keeps the own file unless the new one is chosen`() {
        val p = plan(mapOf("c.lua" to "2"), mapOf("c.lua" to "1"), mapOf("c.lua" to "x"))
        assertTrue(p.writes.isEmpty())
        assertEquals(listOf("c.lua"), p.choose(setOf("c.lua")).writes.map { it.path })
    }

    @Test
    fun `protected files stay even when the release brings them, and are created when missing`() {
        val new = mapOf("config/config.lua" to "2", "config.lua" to "2", "x.local.lua" to "2", "config/config.default.lua" to "2")
        val p = plan(new, new, mapOf("config/config.lua" to "own", "config.lua" to "own", "x.local.lua" to "own"))
        assertEquals(FileAction.KEEP_PROTECTED, p.action("config/config.lua"))
        assertEquals(FileAction.KEEP_PROTECTED, p.action("config.lua"))
        assertEquals(FileAction.KEEP_PROTECTED, p.action("x.local.lua"))
        assertTrue(p.files.first { it.path == "config/config.lua" }.inRelease)
        assertEquals(FileAction.CREATE, p.action("config/config.default.lua"))
        assertEquals(FileAction.CREATE, plan(mapOf("config/config.lua" to "2"), null, emptyMap()).action("config/config.lua"))
    }

    @Test
    fun `protection rules per resource and from the manifest`() {
        val bridge = KeepRules("te_bridge")
        assertEquals("custom/", bridge.match("custom/inventory/mine.lua"))
        assertNull(bridge.match("custom/README.lua"))
        assertEquals("generated/", bridge.match("generated/ox_items.lua"))
        assertEquals("config/garages.lua", KeepRules("te_garage").match("config/garages.lua"))
        assertNull(KeepRules("te_staff").match("config/garages.lua"))
        assertEquals("node_modules", rules.match("web/node_modules/x/index.js"))
        assertEquals("*.log", rules.match("server.log"))
        val manifest = """
            fx_version 'cerulean'
            -- te_update_keep { 'ignored/**' }
            te_update_keep {
                'data/*.json', "stream/custom/**",
                '../escape', '/abs'
            }
        """.trimIndent()
        val globs = KeepRules.fromManifest(manifest)
        assertEquals(listOf("data/*.json", "stream/custom/**"), globs)
        val keep = KeepRules("te_x", globs)
        assertEquals("data/*.json", keep.match("data/prices.json"))
        assertNull(keep.match("data/sub/prices.json"))
        assertEquals("stream/custom/**", keep.match("stream/custom/a/b.ytd"))
        assertNull(keep.match("ignored/a"))
        assertEquals(listOf("one.lua"), KeepRules.fromManifest("te_update_keep 'one.lua'"))
    }

    @Test
    fun `without the old archive nothing is deleted and every shipped file is written`() {
        val p = plan(mapOf("a.lua" to "2", "b.lua" to "2"), null, mapOf("a.lua" to "x", "old.lua" to "1"))
        assertTrue(p.withoutOld)
        assertEquals(FileAction.REPLACE, p.action("a.lua"))
        assertEquals(FileAction.CREATE, p.action("b.lua"))
        assertTrue(p.deletes.isEmpty())
    }

    @Test
    fun `the plan survives the database as JSON with the choice`() {
        val p = plan(mapOf("c.lua" to "2"), mapOf("c.lua" to "1"), mapOf("c.lua" to "x")).choose(setOf("c.lua"))
        assertEquals(p, ResourceUpdatePlan.fromJson(p.toJson()))
        assertNull(ResourceUpdatePlan.fromJson("not json"))
    }
}
