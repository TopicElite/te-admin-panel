package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.TestMessages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The character key format per server (`CharacterIdFormat`): ESX without multicharacter, ESX with the default and an
 * own prefix, QBCore and Qbox. The same cases run in Lua for te_bridge (`src/test/lua/characterid_test.lua`).
 */
class CharacterIdFormatTest {
    private val hash = "1a2b3c4d5e6f7a8b9c0d1a2b3c4d5e6f7a8b9c0d"
    private val profiles = SchemaProfiles()

    @Test
    fun `ESX with multicharacter, the default prefix`() {
        val format = CharacterIdFormat.ESX_MULTICHARACTER
        assertEquals(CharacterKeyParts(2, hash), format.parse("char2:$hash"))
        assertEquals(CharacterKeyParts(12, hash), format.parse("char12:${hash.uppercase()}"))
        assertEquals("char3:$hash", format.build(3, hash)?.value)
        assertNull(format.build(null, hash), "a slot is needed")
        assertEquals("char", format.prefix)
        assertTrue(format.multiCharacter)
        assertNull(format.parse("Char2-$hash"))
        assertNull(format.parse("ABC12345"))
        assertEquals(CharacterIdFormat.MAX_SLOT_SCAN, format.allFor(hash).size)
    }

    @Test
    fun `ESX with an own multicharacter prefix and separator`() {
        val format = CharacterIdFormat.of("Char{slot}-{license}")
        assertEquals(CharacterKeyParts(4, hash), format.parse("Char4-$hash"))
        assertNull(format.parse("char4:$hash"))
        assertEquals("Char1-$hash", format.build(1, hash)?.value)
        assertEquals("Char", format.prefix)
        val dotted = CharacterIdFormat.of("my.char{slot}:{license}")
        assertTrue(dotted.matches("my.char1:$hash"))
        assertFalse(dotted.matches("myXchar1:$hash"), "the dot is text, no wildcard")
    }

    @Test
    fun `ESX without multicharacter, the key is the license`() {
        val format = CharacterIdFormat.LICENSE_ONLY
        assertEquals(CharacterKeyParts(null, hash), format.parse(hash))
        assertEquals(hash, format.build(null, hash)?.value)
        assertEquals(listOf(hash), format.allFor(hash).map { it.value })
        assertFalse(format.multiCharacter, "one character per player")
        assertNull(format.prefix)
        assertNull(format.parse("char1:$hash"))
        val prefixed = CharacterIdFormat.of("license:{license}")
        assertEquals(hash, prefixed.licenseHash("license:$hash"))
    }

    @Test
    fun `QBCore and Qbox use the citizenid, nothing to take apart or build`() {
        val format = CharacterIdFormat.CITIZEN_ID_ONLY
        assertEquals(CharacterKeyParts(null, null), format.parse("ABC12345"))
        assertNull(format.slot("ABC12345"))
        assertNull(format.licenseHash("ABC12345"))
        assertNull(format.build(1, hash))
        assertEquals(emptyList(), format.allFor(hash))
        assertTrue(format.multiCharacter)
        assertFalse(format.matches("char1:$hash"), "':' is no citizenid")
    }

    @Test
    fun `invalid templates are refused with a reason`() {
        listOf(
            "", "{slot}{license}", "{slot}:x", "{license}{citizenid}", "{license}:{license}", "{slot}:{citizenid}",
            "{foo}", "a b{license}", "char{slot}:{license}" + "x".repeat(60), "{license", "ä{license}",
        ).forEach { bad ->
            assertNotNull(CharacterIdFormat.problem(bad), bad)
            assertNull(CharacterIdFormat.orNull(bad), bad)
            assertFailsWith<IllegalArgumentException>(bad) { CharacterIdFormat.of(bad) }
        }
        listOf("char{slot}:{license}", "{license}", "{citizenid}", "license:{license}", "x_{citizenid}").forEach {
            assertNull(CharacterIdFormat.problem(it), it)
        }
    }

    @Test
    fun `the suggestion comes from real keys and counts the hits`() {
        val esx = CharacterIdFormat.suggest(listOf("char1:$hash", "char2:$hash", "char1:${hash.reversed()}"))!!
        assertEquals("char{slot}:{license}", esx.format.template)
        assertEquals(3, esx.matching)
        assertEquals("Char{slot}-{license}", CharacterIdFormat.suggest(listOf("Char1-$hash", "Char2-$hash"))!!.format.template)
        assertEquals("{license}", CharacterIdFormat.suggest(listOf(hash, hash.reversed()))!!.format.template)
        assertEquals("license:{license}", CharacterIdFormat.suggest(listOf("license:$hash"))!!.format.template)
        val qb = CharacterIdFormat.suggest(listOf("ABC12345", "XYZ98765", "broken key"))!!
        assertEquals("{citizenid}", qb.format.template)
        assertEquals(2, qb.matching)
        assertEquals(3, qb.total)
        assertNull(CharacterIdFormat.suggest(emptyList()))
        assertNull(CharacterIdFormat.suggest(listOf("a b", "ü")))
    }

    @Test
    fun `the framework profiles bring their format, an own one wins`() {
        assertEquals(CharacterIdFormat.ESX_MULTICHARACTER, GameSchema(listOf(profiles.framework("esx")!!)).characterIdFormat)
        assertEquals(CharacterIdFormat.CITIZEN_ID_ONLY, GameSchema(listOf(profiles.framework("qbcore")!!)).characterIdFormat)
        assertEquals(CharacterIdFormat.CITIZEN_ID_ONLY, GameSchema(listOf(profiles.framework("qbox")!!)).characterIdFormat)
        assertEquals(CharacterIdFormat.DEFAULT, GameSchema.EMPTY.characterIdFormat)
        val own = SchemaLayer("srv", "Eigene", LayerKind.OVERRIDE, characterId = CharacterIdFormat.LICENSE_ONLY)
        val schema = GameSchema(listOf(profiles.framework("esx")!!, own))
        assertEquals(CharacterIdFormat.LICENSE_ONLY, schema.characterIdFormat)
        assertEquals("srv", schema.characterIdSource)
        assertEquals("esx", GameSchema(listOf(profiles.framework("esx")!!)).characterIdSource)
    }

    @Test
    fun `the format goes through the YAML file and is checked there`() {
        val layer = SchemaLayer("srv", "Eigene", LayerKind.OVERRIDE, characterId = CharacterIdFormat.of("Char{slot}-{license}"))
        assertEquals(layer.characterId, SchemaYaml.read(SchemaYaml.write(layer)).characterId)
        val broken = assertFailsWith<SchemaYamlException> {
            SchemaYaml.read("key: srv\nkind: override\ncharacterId: \"{slot}{license}\"\n")
        }
        assertTrue(TestMessages.german(broken.problems.single()).startsWith("characterId:"))
    }

    @Test
    fun `license ids in both spellings`() {
        assertEquals(hash, LicenseIds.hashOf("license:${hash.uppercase()}"))
        assertEquals(hash, LicenseIds.hashOf(" $hash "))
        assertNull(LicenseIds.hashOf("steam:110000112345678"))
        assertNull(LicenseIds.hashOf("char1:$hash"))
        assertEquals("license:$hash", LicenseIds.identifierOf(hash))
        // Qbox writes license2:<hash> into players.license
        assertEquals(hash, LicenseIds.hashOf("license2:$hash"))
        assertNull(LicenseIds.hashOf("license3:$hash"))
        assertEquals(listOf("license:$hash", hash, "license2:$hash"), LicenseIds.forms(hash))
    }
}
