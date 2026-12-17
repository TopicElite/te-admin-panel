package de.topicelite.admin_panel.enums

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * This mapping decides whether a player may join the server.
 *
 * `allowsFallback = true` switches `SecurityCheckService` to `CheckUserFallback`, which refuses
 * players who have never been on the server. An error type wrongly on `true` lets a problem on
 * **our** side (expired token, empty quota) lock out uninvolved new players by the dozen. An error
 * type wrongly on `false` lets a real CheaterStats outage pass unchecked.
 *
 * That is why both directions are pinned here.
 */
class CheaterStatsErrorTypeTest {

    @Test
    fun `4xx wird dem passenden Fehlertyp zugeordnet`() {
        assertEquals(CheaterStatsErrorType.UNAUTHORIZED, CheaterStatsErrorType.fromHttpStatus(401))
        assertEquals(CheaterStatsErrorType.FORBIDDEN, CheaterStatsErrorType.fromHttpStatus(403))
        assertEquals(CheaterStatsErrorType.OUT_OF_TOKENS, CheaterStatsErrorType.fromHttpStatus(402))
        assertEquals(CheaterStatsErrorType.RATE_LIMITED, CheaterStatsErrorType.fromHttpStatus(429))
    }

    /**
     * CheaterStats uses **429 for two situations** that need opposite measures: an empty quota
     * needs buying more tokens, a rate limit needs slower sending. Only the response body tells
     * them apart. Without this split an empty quota shows as "too many requests" with the hint
     * "briefly throttled", and nobody buys tokens.
     */
    @Test
    fun `429 wird am Body zwischen Kontingent und Ratelimit getrennt`() {
        val tokenLimit = """{"error":"Token limit exceeded","message":"Insufficient tokens. Required: 25, Available: 2"}"""
        val rateLimit = """{"error":"Too Many Requests","message":"Rate limit exceeded. Please slow down.","retry_after_seconds":6}"""

        assertEquals(CheaterStatsErrorType.OUT_OF_TOKENS, CheaterStatsErrorType.fromHttpStatus(429, tokenLimit))
        assertEquals(CheaterStatsErrorType.RATE_LIMITED, CheaterStatsErrorType.fromHttpStatus(429, rateLimit))

        // Without a body it stays a rate limit: guessing would be worse than the more general type.
        assertEquals(CheaterStatsErrorType.RATE_LIMITED, CheaterStatsErrorType.fromHttpStatus(429, null))
        assertEquals(CheaterStatsErrorType.RATE_LIMITED, CheaterStatsErrorType.fromHttpStatus(429, ""))
    }

    @Test
    fun `die Body-Erkennung ist unabhaengig von der Schreibweise`() {
        assertEquals(
            CheaterStatsErrorType.OUT_OF_TOKENS,
            CheaterStatsErrorType.fromHttpStatus(429, """{"error":"TOKEN LIMIT EXCEEDED"}"""),
        )
        assertEquals(
            CheaterStatsErrorType.OUT_OF_TOKENS,
            CheaterStatsErrorType.fromHttpStatus(429, """{"message":"insufficient tokens"}"""),
        )
    }

    @Test
    fun `der Body aendert nur den 429`() {
        // A body that sounds like a quota problem must not reinterpret a 401.
        val tokenLimit = """{"error":"Token limit exceeded"}"""
        assertEquals(CheaterStatsErrorType.UNAUTHORIZED, CheaterStatsErrorType.fromHttpStatus(401, tokenLimit))
        assertEquals(CheaterStatsErrorType.SERVER_ERROR, CheaterStatsErrorType.fromHttpStatus(503, tokenLimit))
        assertEquals(CheaterStatsErrorType.CLIENT_ERROR, CheaterStatsErrorType.fromHttpStatus(400, tokenLimit))
    }

    @Test
    fun `unbekannte 4xx landen im generischen Client-Fehler`() {
        assertEquals(CheaterStatsErrorType.CLIENT_ERROR, CheaterStatsErrorType.fromHttpStatus(400))
        assertEquals(CheaterStatsErrorType.CLIENT_ERROR, CheaterStatsErrorType.fromHttpStatus(404))
        assertEquals(CheaterStatsErrorType.CLIENT_ERROR, CheaterStatsErrorType.fromHttpStatus(418))
    }

    @Test
    fun `der gesamte 5xx-Bereich gilt als Serverfehler`() {
        assertEquals(CheaterStatsErrorType.SERVER_ERROR, CheaterStatsErrorType.fromHttpStatus(500))
        assertEquals(CheaterStatsErrorType.SERVER_ERROR, CheaterStatsErrorType.fromHttpStatus(502))
        assertEquals(CheaterStatsErrorType.SERVER_ERROR, CheaterStatsErrorType.fromHttpStatus(599))
    }

    @Test
    fun `Konfigurationsfehler erlauben KEINEN Fallback`() {
        // These four are our fault; a player must not be locked out for them.
        assertFalse(CheaterStatsErrorType.UNAUTHORIZED.allowsFallback)
        assertFalse(CheaterStatsErrorType.FORBIDDEN.allowsFallback)
        assertFalse(CheaterStatsErrorType.OUT_OF_TOKENS.allowsFallback)
        assertFalse(CheaterStatsErrorType.RATE_LIMITED.allowsFallback)
    }

    @Test
    fun `echte Ausfaelle erlauben den Fallback`() {
        assertTrue(CheaterStatsErrorType.SERVER_ERROR.allowsFallback)
        assertTrue(CheaterStatsErrorType.TIMEOUT.allowsFallback)
        assertTrue(CheaterStatsErrorType.CONNECT_FAILED.allowsFallback)
    }

    @Test
    fun `PARSE_ERROR erlaubt keinen Fallback`() {
        // The API answers, we just no longer understand it. That says nothing about the
        // player, good or bad.
        assertFalse(CheaterStatsErrorType.PARSE_ERROR.allowsFallback)
    }

    @Test
    fun `jeder Fehlertyp hat einen Handlungshinweis`() {
        // The hint shows in the Discord message and on the error page; an empty text would be
        // a useless line there.
        CheaterStatsErrorType.entries.forEach {
            assertTrue(it.hint.isNotBlank(), "Kein Hinweis fuer ${it.name}")
            assertTrue(it.displayName.isNotBlank(), "Kein Anzeigename fuer ${it.name}")
        }
    }
}
