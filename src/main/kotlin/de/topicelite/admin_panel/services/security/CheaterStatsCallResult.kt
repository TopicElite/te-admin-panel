package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.enums.CheaterStatsErrorType

/**
 * Ergebnis eines CheaterStats-API-Aufrufs. „Hat nicht geklappt“ ist hier mehr als ein Zustand,
 * weil der Cache-Fallback neue Spieler abweist: richtig bei einem Ausfall, falsch bei einem
 * abgelaufenen Token. Welcher Fall den Fallback erlaubt, entscheidet
 * [CheaterStatsErrorType.allowsFallback], nicht der Aufrufer.
 */
sealed interface CheaterStatsCallResult {

    /** HTTP 2xx. [rawBody] ist die ungeparste Antwort und wandert so in den Snapshot. */
    data class Success(val rawBody: String, val httpStatus: Int) : CheaterStatsCallResult

    /**
     * Die API war erreichbar und hat mit 4xx geantwortet — also ein Problem auf **unserer** Seite
     * (Token, Kontingent, Ratelimit, fehlerhafte Anfrage). Kein Ausfall, kein Cache-Fallback.
     *
     * @param retryAfterSeconds Wartezeit, die CheaterStats bei einem Ratelimit selbst nennt
     *   (Header `Retry-After` oder `retry_after_seconds` im Body). `null`, wenn nichts dabeistand
     *   oder es gar kein Ratelimit war. `CheaterStatsApiClient` schiebt damit die Drossel nach.
     */
    data class Rejected(
        val httpStatus: Int,
        val body: String,
        val type: CheaterStatsErrorType,
        val retryAfterSeconds: Long? = null,
    ) : CheaterStatsCallResult

    /**
     * Die API war nicht erreichbar (Timeout, Connection refused, 5xx) oder ihre Antwort war nicht
     * lesbar. Nur hier darf der Cache-Fallback greifen — und auch das nur, wenn
     * [CheaterStatsErrorType.allowsFallback] gilt (bei [CheaterStatsErrorType.PARSE_ERROR] nicht:
     * die API läuft, wir verstehen sie nur nicht mehr).
     */
    data class Unreachable(
        val cause: String,
        val type: CheaterStatsErrorType,
    ) : CheaterStatsCallResult

    /**
     * Gar nicht erst aufgerufen — Endpunkt deaktiviert, Kosten über dem Budget oder Kontingent
     * erschöpft. Verbraucht keine Tokens und ist **kein** Fehler; wird nicht als solcher gemeldet.
     */
    data class Skipped(val reason: String) : CheaterStatsCallResult
}
