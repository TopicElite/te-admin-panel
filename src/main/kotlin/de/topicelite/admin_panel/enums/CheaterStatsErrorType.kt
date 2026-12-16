package de.topicelite.admin_panel.enums

/**
 * Warum ein CheaterStats-Aufruf schiefgegangen ist.
 *
 * Die Unterscheidung ist keine Kosmetik, sondern entscheidet über das Verhalten am Connect:
 * Nur bei [SERVER_ERROR], [TIMEOUT] und [CONNECT_FAILED] ist die API **wirklich weg** — dort
 * darf der Fallback (`CheckUserFallback` in `services/security/`) greifen und einen neuen
 * Spieler abweisen. Alles andere ist **unser** Fehler (Token, Kontingent, Ratelimit, Schema) und
 * muss fail-open bleiben; sonst sperrt eine vergessene Token-Verlängerung den halben Server aus.
 *
 * Bis v1.49.5 gab es diese Unterscheidung nicht: der `checkUser`-Aufruf fing jede Exception zu
 * einem einzigen `Unavailable`, und ein HTTP 401 sah für den Connect-Pfad exakt aus wie ein
 * abgestürzter Host.
 */
enum class CheaterStatsErrorType(
    /** Deutsch, steht in der Discord-Meldung und im gespeicherten Kontingent-Fehler; auf Seiten [labelKey]. */
    val displayName: String,
    /** true = die API ist nicht erreichbar, der Cache-Fallback ist zulässig. */
    val allowsFallback: Boolean,
    /** Was das Team tun muss — steht so in der Discord-Meldung und auf der Fehler-Seite. */
    val hint: String,
) : de.topicelite.admin_panel.i18n.Translatable {
    UNAUTHORIZED("Token ungültig", false, "API-Token in der CheaterStats-Konfiguration prüfen."),
    FORBIDDEN("Zugriff verweigert", false, "Plan oder Endpunkt-Freigabe bei CheaterStats prüfen."),
    RATE_LIMITED("Zu viele Anfragen", false, "Ratelimit erreicht — Prüfungen laufen kurzzeitig gedrosselt."),
    OUT_OF_TOKENS("Kontingent aufgebraucht", false, "Token-Kontingent bei CheaterStats aufstocken."),
    CLIENT_ERROR("Anfrage abgelehnt", false, "Anfrage war fehlerhaft — an CheaterStats melden."),
    SERVER_ERROR("Serverfehler bei CheaterStats", true, "Fehler auf Seiten von CheaterStats — an den Anbieter melden."),
    TIMEOUT("Zeitüberschreitung", true, "CheaterStats hat nicht rechtzeitig geantwortet."),
    CONNECT_FAILED("Verbindung fehlgeschlagen", true, "CheaterStats war nicht erreichbar."),
    PARSE_ERROR("Antwort nicht lesbar", false, "Antwortformat hat sich geändert — an CheaterStats melden."),
    ;

    /** Name und Hinweis auf der Fehler-Seite: `cheaterstats.error-type.<wert>` und `….hint`. */
    override val labelKey: String get() = "cheaterstats.error-type." + name.lowercase().replace('_', '-')
    val hintKey: String get() = "$labelKey.hint"

    companion object {

        /**
         * Woran ein 429 als **Kontingent**-Problem zu erkennen ist. Beides kommt vor:
         * `{"error":"Token limit exceeded","message":"Insufficient tokens. Required: 25, Available: 2"}`.
         */
        private val TOKEN_LIMIT_MARKERS = listOf("token limit exceeded", "insufficient tokens")

        /**
         * Ordnet einen HTTP-Statuscode zu. `402` und `429` bekommen eigene Typen, weil beide
         * fachlich „wir haben ein Kontingentproblem" heißen und nicht mit einem echten Ausfall
         * verwechselt werden dürfen.
         *
         * ## ⚠️ 429 heißt bei CheaterStats **zweierlei**
         * Der Anbieter benutzt denselben Statuscode für zwei völlig verschiedene Lagen, und nur
         * der Antwort-Body unterscheidet sie:
         *
         * | Body | Bedeutung | Was hilft |
         * |---|---|---|
         * | `"Token limit exceeded"` / `"Insufficient tokens"` | Kontingent leer | Tokens nachkaufen |
         * | `"Too Many Requests"` + `retry_after_seconds` | echtes Ratelimit | langsamer senden |
         *
         * Ohne [responseBody] landet beides auf [RATE_LIMITED] — mit dem Hinweis „läuft
         * kurzzeitig gedrosselt", der bei einem leeren Kontingent schlicht falsch ist und
         * niemanden zum Nachkaufen bewegt. Auf Prod standen deshalb am 29./30.08.2026 **2.686**
         * Vorfälle unter „Zu viele Anfragen", obwohl das Kontingent aufgebraucht war; erst der
         * Plan-Wechsel hat es beendet, nicht langsameres Senden.
         */
        fun fromHttpStatus(status: Int, responseBody: String? = null): CheaterStatsErrorType = when (status) {
            401 -> UNAUTHORIZED
            403 -> FORBIDDEN
            402 -> OUT_OF_TOKENS
            429 -> if (isTokenLimit(responseBody)) OUT_OF_TOKENS else RATE_LIMITED
            in 500..599 -> SERVER_ERROR
            else -> CLIENT_ERROR
        }

        /** Sagt der Body, dass das **Kontingent** und nicht der Sendetakt das Problem ist? */
        private fun isTokenLimit(responseBody: String?): Boolean {
            val body = responseBody?.lowercase() ?: return false
            return TOKEN_LIMIT_MARKERS.any { it in body }
        }
    }
}
