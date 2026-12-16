package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.utils.Slugs
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerKeyTest {

    @Test
    fun `accepts what the service hands out`() {
        listOf("live", "test-2", "mein-server-1", "1", "a".repeat(ServerKey.MAX_LENGTH)).forEach {
            assertEquals(it, ServerKey(it).value)
        }
        listOf("Mein Server 1", "Grüner Bär", "!!!", "x".repeat(80)).forEach { name ->
            val key = Slugs.free(GameServerService.slug(name), ServerKey.MAX_LENGTH, setOf(GameServerService.slug(name)))
            assertTrue(ServerKey.isValid(key), key)
        }
    }

    @Test
    fun `refuses anything else`() {
        listOf("", " ", "Live", "-x", "a b", "../x", "a_b", "a.b", "a".repeat(ServerKey.MAX_LENGTH + 1)).forEach {
            assertFalse(ServerKey.isValid(it), it)
            assertFailsWith<IllegalArgumentException>(it) { ServerKey(it) }
        }
        assertFalse(ServerKey.isValid(null))
    }

    @Test
    fun `parse reads a key as it comes in a request`() {
        assertEquals(ServerKey("live-server"), ServerKey.parse(" LIVE-server "))
        assertNull(ServerKey.parse(null))
        assertNull(ServerKey.parse(""))
        assertNull(ServerKey.parse("a b"))
        assertNull(ServerKey.parse("../etc"))
    }

    @Test
    fun `orNull takes only the exact spelling`() {
        assertEquals(ServerKey("live"), ServerKey.orNull("live"))
        assertNull(ServerKey.orNull("LIVE"))
        assertNull(ServerKey.orNull(" live"))
        assertNull(ServerKey.orNull(null))
    }

    @Test
    fun `prints as the plain key`() {
        val key = ServerKey("live")
        assertEquals("live", key.toString())
        assertEquals("/settings/servers/live", "/settings/servers/$key")
        assertEquals(key, GameServer(key = "live").serverKey)
    }
}
