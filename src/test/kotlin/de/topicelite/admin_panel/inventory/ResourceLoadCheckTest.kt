package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.inventory.ResourceLoadCheck.Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The file route writes only where a resource loads the file ([ResourceLoadCheck]). */
class ResourceLoadCheckTest {
    private val files = mapOf(
        "[ox]/ox_inventory/fxmanifest.lua" to "files { 'data/*.lua', 'web/build/index.html' }",
        "[ox]/ox_inventory/data/items.lua" to "local function merge(items) end -- generated/ox_items.lua te_panel_items\nreturn merge {\n}",
        "[esx]/esx_basicneeds/fxmanifest.lua" to "shared_scripts { 'config.lua', 'config_items.lua' }",
        "[standalone]/devcore_smoke/fxmanifest.lua" to "shared_script 'configs/**/*.lua'",
        "plain/fxmanifest.lua" to "server_script \"server/*.lua\"",
    )

    private fun check(path: String) = ResourceLoadCheck.check(path) { files[it] }

    @Test
    fun `a file named in the manifest or matched by a glob is loaded`() {
        assertEquals(Result.Loaded, check("[esx]/esx_basicneeds/config_items.lua"))
        assertEquals(Result.Loaded, check("[standalone]/devcore_smoke/configs/zzz_panel_smokeitems.lua"))
        assertEquals(Result.Loaded, check("[standalone]/devcore_smoke/configs/sub/x.lua"))
        assertEquals(Result.Loaded, check("plain/server/main.lua"))
        assertEquals(Result.Loaded, check("[ox]/ox_inventory/data/shops.lua"))
    }

    @Test
    fun `a file the manifest does not name is refused`() {
        val result = check("[esx]/esx_basicneeds/config_other.lua")
        assertIs<Result.NotLoaded>(result)
        assertEquals("inventory.load-check.not-in-manifest", result.message.key)
        assertEquals("esx_basicneeds", result.message.args.first())
        assertIs<Result.NotLoaded>(check("plain/server/sub/main.lua"))
    }

    @Test
    fun `a missing resource is reported as such`() {
        assertIs<Result.NoResource>(check("[scripts]/my_sellshops/config_shops.lua"))
        assertIs<Result.NoResource>(check("items.lua"))
    }

    @Test
    fun `an own file in ox_inventory data needs the stub`() {
        assertEquals(Result.Loaded, check("[ox]/ox_inventory/data/te_panel_items.lua"))
        val withoutStub = ResourceLoadCheck.check("[ox]/ox_inventory/data/te_panel_items.lua") { path ->
            if (path.endsWith("data/items.lua")) "return { water = { label = 'Water' } }" else files[path]
        }
        assertIs<Result.NotLoaded>(withoutStub)
        assertEquals("inventory.load-check.no-stub", withoutStub.message.key)
    }

    @Test
    fun `globs follow fxmanifest`() {
        assertTrue(ResourceLoadCheck.glob("data/*.lua").matches("data/items.lua"))
        assertTrue(!ResourceLoadCheck.glob("data/*.lua").matches("data/x/items.lua"))
        assertTrue(ResourceLoadCheck.glob("data/**").matches("data/x/items.lua"))
        assertTrue(ResourceLoadCheck.glob("**/*.lua").matches("a/b/c.lua"))
    }
}
