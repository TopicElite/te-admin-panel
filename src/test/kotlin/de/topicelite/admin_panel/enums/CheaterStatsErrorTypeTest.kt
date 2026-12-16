package de.topicelite.admin_panel.enums

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Diese Zuordnung entscheidet, ob ein Spieler den Server betreten darf.
 *
 * `allowsFallback = true` schaltet in `SecurityCheckService` auf `CheckUserFallback`, und der
 * weist Spieler ab, die noch nie auf dem Server waren. Steht ein Fehlertyp faelschlich auf `true`,
 * sperrt ein Problem auf **unserer** Seite (abgelaufener Token, leeres Kontingent) reihenweise
 * unbeteiligte Neuspieler aus. Steht er faelschlich auf
 * `false`, laeuft ein echter CheaterStats-Ausfall ungeprueft durch.
 *
 * Deshalb sind beide Richtungen hier festgenagelt.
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
     * CheaterStats benutzt **429 fuer zwei Lagen**, die gegensaetzliche Massnahmen brauchen:
     * ein leeres Kontingent will nachgekauft werden, ein Ratelimit will langsameres Senden.
     * Unterscheidbar sind sie nur am Antwort-Body. Ohne diese Trennung stehen Vorfaelle wie die
     * 2.686 vom 29./30.08.2026 auf Prod unter „Zu viele Anfragen" samt dem Hinweis „laeuft
     * kurzzeitig gedrosselt" — und niemand kauft Tokens nach.
     */
    @Test
    fun `429 wird am Body zwischen Kontingent und Ratelimit getrennt`() {
        val tokenLimit = """{"error":"Token limit exceeded","message":"Insufficient tokens. Required: 25, Available: 2"}"""
        val rateLimit = """{"error":"Too Many Requests","message":"Rate limit exceeded. Please slow down.","retry_after_seconds":6}"""

        assertEquals(CheaterStatsErrorType.OUT_OF_TOKENS, CheaterStatsErrorType.fromHttpStatus(429, tokenLimit))
        assertEquals(CheaterStatsErrorType.RATE_LIMITED, CheaterStatsErrorType.fromHttpStatus(429, rateLimit))

        // Ohne Body bleibt es beim bisherigen Verhalten — raten waere hier schlimmer als der
        // allgemeinere Typ.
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
        // Ein Body, der wie ein Kontingentproblem klingt, darf einen 401 nicht umdeuten.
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
        // Diese vier sind unsere Schuld — ein Spieler darf dafuer nicht ausgesperrt werden.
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
        // Die API antwortet, wir verstehen sie nur nicht mehr. Daraus laesst sich ueber den
        // Spieler nichts ableiten — weder gut noch schlecht.
        assertFalse(CheaterStatsErrorType.PARSE_ERROR.allowsFallback)
    }

    @Test
    fun `jeder Fehlertyp hat einen Handlungshinweis`() {
        // Der Hinweis steht in der Discord-Meldung und auf der Fehler-Seite; ein leerer Text
        // waere dort eine unbrauchbare Zeile.
        CheaterStatsErrorType.entries.forEach {
            assertTrue(it.hint.isNotBlank(), "Kein Hinweis fuer ${it.name}")
            assertTrue(it.displayName.isNotBlank(), "Kein Anzeigename fuer ${it.name}")
        }
    }
}
