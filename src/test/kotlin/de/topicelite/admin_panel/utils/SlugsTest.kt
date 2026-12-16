package de.topicelite.admin_panel.utils

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SlugsTest {

    @Test
    fun `spells out umlauts and joins the rest with dashes`() {
        assertEquals("items-shops-crafting", Slugs.of("Items, Shops, Crafting"))
        assertEquals("gruener-baer", Slugs.of("Grüner Bär"))
        assertEquals("", Slugs.of("♥"))
    }

    @Test
    fun `bounded slug is cut without a trailing dash and falls back when empty`() {
        assertEquals("mein-server-1", Slugs.of("  Mein Server #1 ", 32, "server"))
        assertEquals("abc", Slugs.of("abc def", 4, "x"))
        assertEquals("sso", Slugs.of("!!!", 32, "sso"))
        assertEquals(32, Slugs.of("x".repeat(80), 32, "server").length)
    }

    @Test
    fun `free key counts up and keeps room for the suffix`() {
        assertEquals("main", Slugs.free("main", 32, setOf("other")))
        assertEquals("main-3", Slugs.free("main", 32, setOf("main", "main-2")))
        val long = "a".repeat(32)
        assertEquals("a".repeat(28) + "-2", Slugs.free(long, 32, setOf(long)))
    }
}
