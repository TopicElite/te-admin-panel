package de.topicelite.admin_panel.configchannel

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Blocks of resources without a module: who edits them, which JSON passes, how the editor shows it. */
class GenericConfigBlockTest {
    private fun user(test: Boolean = false, live: Boolean = false, admin: Boolean = false) = WebUser(
        user = User(username = "U", discordIdLong = 1L),
        permissions = WebUserPermissions(canTransferDeployRequestsTest = test, canTransferDeployRequestsLive = live),
        administratorGranted = admin,
    )

    @Test
    fun `any transfer right or admin may edit, no file route`() {
        val block = GenericConfigBlock("te_presets", "layouts")
        assertTrue(block.mayEdit(user(test = true)))
        assertTrue(block.mayEdit(user(live = true)))
        assertTrue(block.mayEdit(user(admin = true)))
        assertFalse(block.mayEdit(user()))
        assertFalse(block.supportsFile)
        assertEquals("te_presets/layouts", block.key)
        assertEquals("""{"a":1}""", block.withDraft("""{"a":1}""").draft())
        assertEquals("{}", block.withDraft(null).draft())
    }

    @Test
    fun `only a JSON object or list within the limit passes`() {
        assertNull(GenericConfigBlock.problem("""{"presets":[]}"""))
        assertNull(GenericConfigBlock.problem("[]"))
        assertEquals("config.generic.error.invalid-json", GenericConfigBlock.problem("{broken")?.key)
        assertEquals("config.generic.error.invalid-json", GenericConfigBlock.problem("42")?.key)
        assertEquals("config.generic.error.invalid-json", GenericConfigBlock.problem("")?.key)
        val large = "[\"" + "x".repeat(GenericConfigBlock.MAX_EDIT_BYTES) + "\"]"
        assertEquals("config.generic.error.too-large", GenericConfigBlock.problem(large)?.key)
    }

    @Test
    fun `the editor gets indented JSON, broken text unchanged`() {
        assertTrue(GenericConfigBlock.pretty("""{"a":[1]}""").contains("\n"))
        assertEquals("{}", GenericConfigBlock.pretty(null))
        assertEquals("{broken", GenericConfigBlock.pretty("{broken"))
    }
}
