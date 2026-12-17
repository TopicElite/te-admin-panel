package de.topicelite.admin_panel.services.security

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The response must be read with a **Kotlin-aware** mapper. A plain `ObjectMapper()` without the
 * Kotlin module fails on every response **with hits** (no no-arg constructor of
 * `CheaterStatsServerEntry`), which runs as PARSE_ERROR into the fail-open branch and lets exactly
 * the suspicious players through while clean ones are checked normally.
 *
 * Empty responses parse without the Kotlin module too, so no trivial case shows the error. That is
 * why a **real** response is used here.
 */
class CheaterStatsApiResponseParsingTest {

    private val mapper = jacksonObjectMapper()

    /** A real response with hits, verbatim. */
    private val realResponse = """
        {"game":"gta","user":"100000000000000001","type":"cheating","blacklistedCount":1,
         "data":[{"serverId":"100000000000000002","serverName":"Example Community",
         "roles":[{"id":"100000000000000003","name":"Member","roleDetected":"2025-09-13T12:32:08.164Z"},
                  {"id":"100000000000000004","name":"Self Roles","roleDetected":"2025-09-13T12:32:08.164Z"}],
         "messageCount":0,"joinedTimestamp":"2025-09-13T12:27:59.000Z"}]}
    """.trimIndent()

    @Test
    fun `Antwort mit Treffern wird vollstaendig geparst`() {
        val parsed = mapper.readValue(realResponse, CheaterStatsApiResponse::class.java)

        assertEquals("gta", parsed.game)
        assertEquals("cheating", parsed.type)
        assertEquals(1, parsed.data.size)

        val entry = parsed.data.first()
        assertEquals("100000000000000002", entry.serverId)
        assertEquals("Example Community", entry.serverName)
        assertEquals("2025-09-13T12:27:59.000Z", entry.joinedTimestamp)
        assertEquals(2, entry.roles.size)
        // Roles arrive as "id"/"name" and are renamed via @JsonProperty.
        assertEquals("100000000000000003", entry.roles.first().roleId)
        assertEquals("Member", entry.roles.first().roleName)
        assertEquals("2025-09-13T12:32:08.164Z", entry.roles.first().roleDetected)
    }

    @Test
    fun `unbekannte Felder brechen das Parsen nicht`() {
        // blacklistedCount and messageCount are in no DTO: CheaterStats may add fields at any time
        // without breaking the check.
        val parsed = mapper.readValue(realResponse, CheaterStatsApiResponse::class.java)
        assertTrue(parsed.data.isNotEmpty())
    }

    @Test
    fun `saubere Antwort ohne Treffer`() {
        val clean = """{"game":"gta","user":"123","type":"clean","data":[]}"""
        val parsed = mapper.readValue(clean, CheaterStatsApiResponse::class.java)
        assertTrue(parsed.data.isEmpty())
    }

    @Test
    fun `fehlendes data-Feld ergibt eine leere Liste`() {
        val parsed = mapper.readValue("""{"game":"gta","user":"123"}""", CheaterStatsApiResponse::class.java)
        assertTrue(parsed.data.isEmpty())
    }

    @Test
    fun `Eintrag ohne Rollen und ohne joinedTimestamp`() {
        val minimal = """{"data":[{"serverId":"1","serverName":"X"}]}"""
        val parsed = mapper.readValue(minimal, CheaterStatsApiResponse::class.java)
        val entry = parsed.data.single()
        assertEquals("1", entry.serverId)
        assertTrue(entry.roles.isEmpty())
        assertEquals(null, entry.joinedTimestamp)
    }
}
