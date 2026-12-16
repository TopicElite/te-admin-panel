package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The character key format against real rows: ESX without multicharacter, ESX with the default and with an own
 * prefix, QBCore. Suggestion, slots, license and the slot table per profile.
 */
@Testcontainers(disabledWithoutDocker = true)
class CharacterIdDbTest {
    private val profiles = SchemaProfiles()

    private fun session(database: String, framework: String, scripts: List<String> = emptyList(), format: CharacterIdFormat? = null): GameSession {
        val own = format?.let { SchemaLayer("srv", "Eigene", LayerKind.OVERRIDE, characterId = it) }
        val layers = listOf(profiles.framework(framework)!!) + scripts.map { profiles.script(it)!! } + listOfNotNull(own)
        return GameSession(GameSql.context(GameTestDatabases.dataSource(database), SQLDialect.MARIADB), GameSchema(layers))
    }

    private fun fit(s: GameSession) = GameSchemaProbe.characterIdFit(s.schema, GameSchemaProbe.characterIdSamples(s.schema, s.sql)!!)

    @Test
    fun `ESX with multicharacter, default format fits, slots from the key and the slot table`() {
        val esx = session("esx", "esx", listOf("esx_multicharacter"))
        val fit = fit(esx)
        assertEquals(CharacterIdFormat.ESX_MULTICHARACTER, fit.format)
        assertEquals(fit.total, fit.matching)
        assertFalse(fit.suggestsOther)
        val chars = CharacterQueries.findByLicenseHash(esx, "aaaa1111")!!
        assertEquals(listOf(1, 2), chars.map { it.slot })
        assertEquals(listOf("aaaa1111", "aaaa1111"), chars.map { it.licenseHash })

        assertTrue(CharacterSlotQueries.available(esx.schema))
        assertEquals(3, CharacterSlotQueries.get(esx, listOf("aaaa1111")))
        assertNull(CharacterSlotQueries.get(esx, listOf("bbbb2222")))
        assertTrue(CharacterSlotQueries.set(esx, "bbbb2222", 4))
        assertEquals(4, CharacterSlotQueries.get(esx, listOf("bbbb2222")))
        val written = esx.sql.fetchValue("SELECT identifier FROM multicharacter_slots WHERE slots = 4", String::class.java)
        assertEquals("bbbb2222", written, "the table writes bare hashes, so does the new row")
    }

    @Test
    fun `ESX without multicharacter, the rows suggest the license, one character and no slots`() {
        val hash = "dddd4444dddd4444dddd4444dddd4444dddd4444"
        val default = fit(session("esx_single", "esx"))
        assertTrue(default.suggestsOther, "the ESX default does not fit a bare license")
        assertEquals(CharacterIdFormat.LICENSE_ONLY, default.suggestion!!.format)

        val single = session("esx_single", "esx", format = CharacterIdFormat.LICENSE_ONLY)
        assertEquals(1, fit(single).matching)
        val emil = CharacterQueries.findByLicenseHash(single, hash)!!.single()
        assertEquals("Emil", emil.firstName)
        assertEquals(1, emil.slot)
        assertEquals(hash, emil.licenseHash)
        assertFalse(CharacterSlotQueries.available(single.schema), "no multicharacter, no slot functions")
    }

    @Test
    fun `ESX with an own prefix, suggested from the rows, slots and license read through it`() {
        val hash = "eeee5555eeee5555eeee5555eeee5555eeee5555"
        val default = fit(session("esx_custom", "esx", listOf("zsx_multicharacter")))
        assertEquals(0, default.matching)
        assertEquals("Char{slot}-{license}", default.suggestion!!.format.template)
        assertEquals(2, default.suggestion.matching)

        val custom = session("esx_custom", "esx", listOf("zsx_multicharacter"), CharacterIdFormat.of("Char{slot}-{license}"))
        val chars = CharacterQueries.findByLicenseHash(custom, hash)!!
        assertEquals(listOf("Frida", "Gero"), chars.map { it.firstName })
        assertEquals(listOf(1, 2), chars.map { it.slot })
        assertTrue(chars.all { it.licenseHash == hash })

        assertTrue(CharacterSlotQueries.available(custom.schema))
        assertTrue(CharacterSlotQueries.set(custom, hash, 2))
        assertEquals(2, CharacterSlotQueries.get(custom, listOf(hash)))
        val written = custom.sql.fetchValue("SELECT identifier FROM zsx_multicharacter_slots", String::class.java)
        assertEquals("license:$hash", written, "an empty table gets license:<hash>")
    }

    @Test
    fun `QBCore, citizenid, slot from players cid, license from its column`() {
        val qb = session("qbcore", "qbcore")
        val fit = fit(qb)
        assertEquals(CharacterIdFormat.CITIZEN_ID_ONLY, fit.format)
        assertEquals(1, fit.matching)
        assertFalse(fit.suggestsOther)
        val dora = CharacterQueries.find(qb, CharacterId("ABC12345"))!!
        assertEquals(1, dora.slot)
        assertEquals("cccc3333", dora.licenseHash)
        assertFalse(CharacterSlotQueries.available(qb.schema), "no slot table mapped")
    }
}
