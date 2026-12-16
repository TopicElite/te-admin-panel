package de.topicelite.admin_panel.discord

import de.topicelite.admin_panel.entities.User
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class DiscordIdTest {

    @Test
    fun `nur positive Zahlen sind Discord-IDs`() {
        assertEquals(175928847299117063L, DiscordId(175928847299117063L).value)
        assertFailsWith<IllegalArgumentException> { DiscordId(0) }
        assertFailsWith<IllegalArgumentException> { DiscordId(-1) }
    }

    @Test
    fun `orNull lehnt null, Null und negative Zahlen ab`() {
        assertEquals(DiscordId(42), DiscordId.orNull(42))
        assertNull(DiscordId.orNull(null))
        assertNull(DiscordId.orNull(0))
        assertNull(DiscordId.orNull(-42))
    }

    @Test
    fun `parse nimmt nur Ziffern, getrimmt`() {
        assertEquals(DiscordId(175928847299117063L), DiscordId.parse(" 175928847299117063 "))
        assertNull(DiscordId.parse(null))
        assertNull(DiscordId.parse(""))
        assertNull(DiscordId.parse("0"))
        assertNull(DiscordId.parse("+42"))
        assertNull(DiscordId.parse("-42"))
        assertNull(DiscordId.parse("discord:42"))
        assertNull(DiscordId.parse("12a"))
        assertNull(DiscordId.parse("99999999999999999999"))
    }

    @Test
    fun `Ausgabe ist die Zahl wie vorher`() {
        val id = DiscordId(175928847299117063L)
        assertEquals("175928847299117063", id.toString())
        assertEquals("redirect:/user/175928847299117063/view", "redirect:/user/$id/view")
    }

    @Test
    fun `Beispiel-ID aus der Discord-Doku`() {
        assertEquals(
            LocalDateTime.of(2016, 4, 30, 11, 18, 25, 796_000_000),
            DiscordId(175928847299117063L).createdAt,
        )
    }

    @Test
    fun `kleinste ID liegt am Nullpunkt der Discord-IDs`() {
        assertEquals(LocalDateTime.of(2015, 1, 1, 0, 0), DiscordId(1).createdAt)
    }

    @Test
    fun `gespeicherter Nutzer liefert seine ID`() {
        assertEquals(DiscordId(42), User(username = "Spieler", discordIdLong = 42).discordId)
    }
}
