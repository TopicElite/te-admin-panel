package de.topicelite.admin_panel.enums

/**
 * Why a CheaterStats call failed.
 *
 * The distinction decides the behaviour on connect: only for [SERVER_ERROR], [TIMEOUT] and
 * [CONNECT_FAILED] is the API **really gone**, so the fallback (`CheckUserFallback` in
 * `services/security/`) may kick in and reject a new player. Everything else is **our** fault
 * (token, quota, rate limit, schema) and must stay fail-open; otherwise a forgotten token renewal
 * locks out half the server.
 */
enum class CheaterStatsErrorType(
    /** German; appears in the Discord message and the stored quota error. Pages use [labelKey]. */
    val displayName: String,
    /** true = the API is unreachable, the cache fallback is allowed. */
    val allowsFallback: Boolean,
    /** What the team has to do; shown in the Discord message and on the error page. */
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

    /** Name and hint on the error page: `cheaterstats.error-type.<value>` and `….hint`. */
    override val labelKey: String get() = "cheaterstats.error-type." + name.lowercase().replace('_', '-')
    val hintKey: String get() = "$labelKey.hint"

    companion object {

        /**
         * How a 429 is recognised as a **quota** problem. Both variants occur:
         * `{"error":"Token limit exceeded","message":"Insufficient tokens. Required: 25, Available: 2"}`.
         */
        private val TOKEN_LIMIT_MARKERS = listOf("token limit exceeded", "insufficient tokens")

        /**
         * Maps an HTTP status code. `402` and `429` get their own types because both mean
         * "we have a quota problem" and must not be confused with a real outage.
         *
         * ## ⚠️ 429 means **two things** at CheaterStats
         * The provider uses the same status code for two very different situations; only the
         * response body tells them apart:
         *
         * | Body | Meaning | Remedy |
         * |---|---|---|
         * | `"Token limit exceeded"` / `"Insufficient tokens"` | quota empty | buy tokens |
         * | `"Too Many Requests"` + `retry_after_seconds` | real rate limit | send slower |
         *
         * Without [responseBody] both end up as [RATE_LIMITED], whose "briefly throttled" hint is
         * simply wrong for an empty quota and prompts nobody to buy more.
         */
        fun fromHttpStatus(status: Int, responseBody: String? = null): CheaterStatsErrorType = when (status) {
            401 -> UNAUTHORIZED
            403 -> FORBIDDEN
            402 -> OUT_OF_TOKENS
            429 -> if (isTokenLimit(responseBody)) OUT_OF_TOKENS else RATE_LIMITED
            in 500..599 -> SERVER_ERROR
            else -> CLIENT_ERROR
        }

        /** Whether the body says the **quota**, not the send rate, is the problem. */
        private fun isTokenLimit(responseBody: String?): Boolean {
            val body = responseBody?.lowercase() ?: return false
            return TOKEN_LIMIT_MARKERS.any { it in body }
        }
    }
}
