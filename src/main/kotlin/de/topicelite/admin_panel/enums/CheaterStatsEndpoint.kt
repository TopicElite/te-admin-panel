package de.topicelite.admin_panel.enums

/**
 * Die Endpunkte der CheaterStats-API v2 samt ihrer Token-Kosten.
 *
 * Doku: https://docs.cheaterstats.cc/docs — die Preise stehen dort und werden hier gespiegelt,
 * damit das Panel den Verbrauch **vor** dem Aufruf kennt (Budget-Prüfung) und ihn **nach** dem
 * Aufruf mitschreiben kann.
 *
 * ⚠️ [tokenCost] ist eine Kopie einer fremden Preisliste. Ändert CheaterStats die Preise, stimmt
 * die Zahl hier still nicht mehr. Deshalb wird auf jedem Snapshot der Preis **zum Abrufzeitpunkt**
 * mitgeschrieben, statt ihn später aus dem Enum nachzuschlagen — sonst würde eine Preisänderung
 * rückwirkend die gesamte Verbrauchshistorie verfälschen. Die Gegenprobe liefert `apikeystats`
 * (kostenlos): weicht unsere Summe von `tokensUsed` ab, stimmt entweder die Preisliste nicht mehr
 * oder es benutzt noch jemand denselben Key.
 */
enum class CheaterStatsEndpoint(
    val displayName: String,
    /** Pfad relativ zur Basis-URL, ohne führenden Schrägstrich. */
    val path: String,
    /** Name des Query-Parameters, der die gesuchte Identität trägt. */
    val queryParam: String,
    val tokenCost: Int,
    /** false = liefert nie ein Ban-Signal (reine Verwaltungsabfrage). */
    val supportsBanSignal: Boolean = true,
    /**
     * Welche Kennzahlen dieser Endpunkt liefert und die deshalb als Schwelle einstellbar sind.
     *
     * ⚠️ Diese Liste **muss** zum passenden Zweig in `CheaterStatsSignalEvaluator.match` passen.
     * Sie steuert, was die Konfigurationsseite anbietet; eine Kennzahl, die hier steht, aber dort
     * fehlt, wäre ein Feld ohne Wirkung — genau der Zustand, in dem `checkUser` bis v1.55.0 war.
     */
    val metrics: List<CheaterStatsMetric> = emptyList(),
) : de.topicelite.admin_panel.i18n.Translatable {
    CHECK_USER(
        "Server-Einträge", "gta/checkUser", "memberId", 3,
        metrics = listOf(CheaterStatsMetric.SERVER_COUNT, CheaterStatsMetric.FLAGGED_SERVER_COUNT),
    ),
    THREADSCORE(
        "Threat-/Trust-Score", "threadscore", "memberId", 4,
        metrics = listOf(
            CheaterStatsMetric.THREAT_SCORE,
            CheaterStatsMetric.TRUST_SCORE_MAX,
            CheaterStatsMetric.RISK_LEVEL,
        ),
    ),
    CHECK_MESSAGES(
        "Nachrichten-Suche", "checkMessages", "memberId", 6,
        metrics = listOf(CheaterStatsMetric.MESSAGE_HITS),
    ),
    ACBANS(
        "Anticheat-Bans", "acbans", "discordId", 25,
        metrics = listOf(
            CheaterStatsMetric.RISK_SCORE,
            CheaterStatsMetric.RISK_LEVEL,
            CheaterStatsMetric.CUSTOMER_GUILDS,
            CheaterStatsMetric.BAN_COUNT,
            CheaterStatsMetric.GAME_BANS,
            CheaterStatsMetric.HWID_COUNT,
            CheaterStatsMetric.VAC_BAN,
        ),
    ),
    WS(
        "Ban-Datenbank (WS)", "ws", "discordId", 25,
        metrics = listOf(
            CheaterStatsMetric.ACTIVE_BAN_COUNT,
            CheaterStatsMetric.BAN_COUNT,
            CheaterStatsMetric.DISTINCT_SERVERS,
            CheaterStatsMetric.THREAT_SCORE,
            CheaterStatsMetric.RISK_LEVEL,
        ),
    ),
    OCEAN(
        "Ocean (Alt-Accounts)", "ocean", "discordId", 2,
        metrics = listOf(CheaterStatsMetric.RELATED_ACCOUNTS),
    ),
    APIKEY_STATS("Kontingent-Status", "apikeystats", "", 0, supportsBanSignal = false),
    ;

    /** Kostet der Endpunkt Tokens? `apikeystats` ist der einzige kostenlose. */
    val isFree: Boolean get() = tokenCost == 0

    /** Lässt sich für diesen Endpunkt überhaupt eine Schwelle einstellen? */
    val isConfigurable: Boolean get() = metrics.isNotEmpty()

    /**
     * Name auf umgestellten Seiten (`user.cs.endpoint.*`, Nutzerakte). [displayName] bleibt deutsch,
     * weil er in Ban-Gründen, Discord-Meldungen und gespeicherten Fehlern steht.
     */
    override val labelKey: String get() = "user.cs.endpoint." + name.lowercase().replace('_', '-')
}
