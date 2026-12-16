package de.topicelite.admin_panel.enums

/**
 * Eine einstellbare Kennzahl — das Bindeglied zwischen Konfigurationsseite und Auswerter.
 *
 * ## Warum es diesen Typ gibt
 * Welche Schwelle bei welchem Endpunkt überhaupt etwas bedeutet, stand vorher an **zwei** Stellen:
 * im `when`-Block des Auswerters und, von Hand nachgebaut, in den `th:if`-Bedingungen des
 * Templates. Beide konnten auseinanderlaufen, ohne dass etwas rot wurde — die Seite hätte ein
 * Feld angeboten, das nie ausgewertet wird, oder eines verschwiegen, das wirkt. Genau dieser
 * Fehler steckte schon im Bestand: `checkUser` zeigte Schwellen an, die niemand las.
 *
 * Jetzt liefert [CheaterStatsEndpoint.metrics] die Liste, das Template rendert sie per `th:each`,
 * und der Auswerter liest dieselben Felder.
 *
 * > ⚠️ **Wer hier eine Kennzahl ergänzt, muss drei Stellen anfassen:** dieses Enum, die
 * > Zuordnung in [CheaterStatsEndpoint.metrics] und den passenden Zweig in
 * > `CheaterStatsSignalEvaluator.match`. Fehlt der dritte Schritt, steht das Feld in der
 * > Oberfläche und tut nichts. Dazu Name und Hinweis `cheaterstats.metric.<wert>` und `….hint` in beiden
 * > Sprachen (`i18n/cheaterstats*.properties`).
 */
enum class CheaterStatsMetric(
    val type: CheaterStatsMetricType,
) : de.topicelite.admin_panel.i18n.Translatable {
    SERVER_COUNT(CheaterStatsMetricType.INT),
    FLAGGED_SERVER_COUNT(CheaterStatsMetricType.INT),
    THREAT_SCORE(CheaterStatsMetricType.INT),
    TRUST_SCORE_MAX(CheaterStatsMetricType.INT),
    RISK_LEVEL(CheaterStatsMetricType.LEVEL),
    RISK_SCORE(CheaterStatsMetricType.DOUBLE),
    CUSTOMER_GUILDS(CheaterStatsMetricType.INT),
    BAN_COUNT(CheaterStatsMetricType.INT),
    ACTIVE_BAN_COUNT(CheaterStatsMetricType.INT),
    GAME_BANS(CheaterStatsMetricType.INT),
    HWID_COUNT(CheaterStatsMetricType.INT),
    VAC_BAN(CheaterStatsMetricType.BOOLEAN),
    DISTINCT_SERVERS(CheaterStatsMetricType.INT),
    RELATED_ACCOUNTS(CheaterStatsMetricType.INT),
    MESSAGE_HITS(CheaterStatsMetricType.INT),
    ;

    override val labelKey: String get() = "cheaterstats.metric." + name.lowercase().replace('_', '-')
    val hintKey: String get() = "$labelKey.hint"

    /** Formularfeld-Name — bewusst der Enum-Name, damit Template und Controller nicht raten. */
    val fieldName: String get() = name
}

/** Wie das Feld in der Oberfläche gerendert und wieder eingelesen wird. */
enum class CheaterStatsMetricType {
    INT,
    DOUBLE,
    /** Auswahl aus [CheaterStatsRiskLevel]. */
    LEVEL,
    /** Häkchen — „gesetzt" heißt hier nicht „Schwelle", sondern „gilt als Grund". */
    BOOLEAN,
    ;

    val isNumeric: Boolean get() = this == INT || this == DOUBLE
}
