package de.topicelite.admin_panel.utils

import de.topicelite.admin_panel.gameschema.CharacterIdFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The masks of `LogRedaction`: short, uniform, never the whole value. */
class LogRedactionTest {
    private val hash = "3F9A1b2c3d4e5f60718293a4b5c6d7e8f9a0b1c2"

    @Test
    fun `character keys keep their form, the license hash only its first four characters`() {
        assertEquals("char1:3f9a…", LogRedaction.characterKey("char1:$hash", CharacterIdFormat.ESX_MULTICHARACTER))
        assertEquals("char12:3f9a…", LogRedaction.characterKey("char12:$hash", CharacterIdFormat.ESX_MULTICHARACTER))
        assertEquals("Char2-3f9a…", LogRedaction.characterKey("Char2-$hash", CharacterIdFormat.of("Char{slot}-{license}")))
        assertEquals("3f9a…", LogRedaction.characterKey(hash, CharacterIdFormat.LICENSE_ONLY))
        assertEquals("AB…", LogRedaction.characterKey("ABC12345", CharacterIdFormat.CITIZEN_ID_ONLY))
    }

    @Test
    fun `a key of another form shows only its length`() {
        assertEquals("?(8)", LogRedaction.characterKey("ABC12345", CharacterIdFormat.ESX_MULTICHARACTER))
        assertEquals("?(0)", LogRedaction.characterKey("", CharacterIdFormat.ESX_MULTICHARACTER))
        assertEquals("—", LogRedaction.characterKey(null, CharacterIdFormat.ESX_MULTICHARACTER))
    }

    @Test
    fun `the mask never contains the whole hash`() {
        val masked = LogRedaction.characterKey("char1:$hash", CharacterIdFormat.ESX_MULTICHARACTER)
        assertFalse(hash.lowercase().take(5) in masked)
    }

    @Test
    fun `phone numbers keep the last four digits`() {
        assertEquals("…4567", LogRedaction.phone("01761234567"))
        assertEquals("…4567", LogRedaction.phone(" 555-4567 "))
        assertEquals("…34", LogRedaction.phone("1234"))
        assertEquals("—", LogRedaction.phone(null))
        assertEquals("—", LogRedaction.phone("  "))
    }

    @Test
    fun `plates keep the first two characters, short ones only their length`() {
        assertEquals("AB…", LogRedaction.plate("AB 123 CD"))
        assertEquals("XY…", LogRedaction.plate(" XYZ1 "))
        assertEquals("?(3)", LogRedaction.plate("ABC"))
        assertEquals("—", LogRedaction.plate(null))
    }
}
