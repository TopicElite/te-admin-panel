package de.topicelite.admin_panel.gameschema

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CharacterIdTest {

    @Test
    fun `every form of key is valid text up to 64 characters`() {
        listOf("char1:aaaa1111", "aaaa1111bbbb2222", "ABC12345", "x".repeat(CharacterId.MAX_LENGTH))
            .forEach { assertTrue(CharacterId.isValid(it), it) }
        listOf(null, "", "   ", "\t", "x".repeat(CharacterId.MAX_LENGTH + 1))
            .forEach { assertFalse(CharacterId.isValid(it), it.toString()) }
        assertFailsWith<IllegalArgumentException> { CharacterId(" ") }
        assertFailsWith<IllegalArgumentException> { CharacterId("x".repeat(CharacterId.MAX_LENGTH + 1)) }
    }

    @Test
    fun `parse trims, orNull keeps the exact spelling`() {
        assertEquals("char1:abc", CharacterId.parse("  char1:abc ")?.value)
        assertEquals(" char1:abc", CharacterId.orNull(" char1:abc")?.value)
        assertEquals("char1:abc", CharacterId.orNull("char1:abc")?.value)
        listOf(null, "", "  ", "x".repeat(CharacterId.MAX_LENGTH + 1)).forEach {
            assertNull(CharacterId.parse(it))
            assertNull(CharacterId.orNull(it))
        }
        // Trimming brings an overlong text back into range for parse, never for orNull.
        val padded = " " + "x".repeat(CharacterId.MAX_LENGTH) + " "
        assertEquals("x".repeat(CharacterId.MAX_LENGTH), CharacterId.parse(padded)?.value)
        assertNull(CharacterId.orNull(padded))
    }

    @Test
    fun `prints and compares as its text`() {
        val id = CharacterId("char2:abc123")
        assertEquals("char2:abc123", id.toString())
        assertEquals("Charakter: $id", "Charakter: char2:abc123")
        assertEquals(id, CharacterId("char2:abc123"))
        assertEquals(setOf(id), setOf(CharacterId.parse(" char2:abc123")))
        val boxed: Any = id
        assertEquals("char2:abc123", boxed.toString())
    }
}
