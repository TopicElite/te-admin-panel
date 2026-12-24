package de.topicelite.admin_panel.configchannel

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.modules.ModuleService
import org.mockito.Mockito
import org.mockito.Mockito.mock
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.support.StaticListableBeanFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Register of the config blocks: names the game database accepts, modules that are off, who sees a block. */
class ConfigBlocksTest {
    private class Block(override val resource: String, override val name: String, override val module: String? = null) : ConfigBlock {
        override val labelKey = "config.title"
        override fun mayEdit(user: WebUser) = user.user.username == "Editor"
        override fun draft() = "{}"
    }

    private val modules = mock(ModuleService::class.java).also {
        Mockito.`when`(it.isEnabled("zones")).thenReturn(false)
        Mockito.`when`(it.isEnabled("other")).thenReturn(true)
    }

    private fun provider(vararg blocks: ConfigBlock): ObjectProvider<ConfigBlock> =
        StaticListableBeanFactory().apply { blocks.forEachIndexed { i, b -> addBean("block$i", b) } }.getBeanProvider(ConfigBlock::class.java)

    @Test
    fun `names follow the rule of te_bridge`() {
        assertTrue(ConfigBlock.validName("te_example"))
        assertTrue(ConfigBlock.validName("zones.v2"))
        assertFalse(ConfigBlock.validName("a/b"))
        assertFalse(ConfigBlock.validName(""))
        assertFalse(ConfigBlock.validName("x".repeat(65)))
        assertFailsWith<IllegalArgumentException> { ConfigBlocks(provider(Block("te example", "x")), modules) }
        assertFailsWith<IllegalArgumentException> { ConfigBlocks(provider(Block("a", "b"), Block("a", "b")), modules) }
    }

    @Test
    fun `blocks of a module that is off are hidden, others only for whoever may edit them`() {
        val blocks = ConfigBlocks(provider(Block("te_example", "zones", "zones"), Block("te_other", "other", "other"), Block("te_x", "y")), modules)
        assertEquals(listOf("te_other/other", "te_x/y"), blocks.active().map { it.key })
        assertEquals(null, blocks.find("te_example/zones"))
        val editor = WebUser(user = User(username = "Editor", discordIdLong = 1L))
        val other = WebUser(user = User(username = "Other", discordIdLong = 2L))
        val admin = WebUser(user = User(username = "Admin", discordIdLong = 3L), administratorGranted = true)
        assertEquals(2, blocks.visibleTo(editor).size)
        assertTrue(blocks.visibleTo(other).isEmpty())
        assertEquals(2, blocks.visibleTo(admin).size)
        assertTrue(ConfigBlocks(provider(), modules).all.isEmpty(), "no script module, no block")
    }
}
