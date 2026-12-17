package de.topicelite.admin_panel.enums

/**
 * A configurable metric: the link between the configuration page and the evaluator.
 *
 * [CheaterStatsEndpoint.metrics] supplies the list, the template renders it via `th:each` and the
 * evaluator reads the same fields, so the page cannot offer a threshold nobody evaluates (or hide one
 * that applies).
 *
 * > ⚠️ **Adding a metric touches three places:** this enum, the mapping in
 * > [CheaterStatsEndpoint.metrics] and the matching branch in `CheaterStatsSignalEvaluator.match`.
 * > Without the third step the field shows up in the UI and does nothing. Also add name and hint
 * > `cheaterstats.metric.<value>` and `….hint` in both languages (`i18n/cheaterstats*.properties`).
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

    /** Form field name; deliberately the enum name so template and controller need not guess. */
    val fieldName: String get() = name
}

/** How the field is rendered in the UI and read back. */
enum class CheaterStatsMetricType {
    INT,
    DOUBLE,
    /** Choice from [CheaterStatsRiskLevel]. */
    LEVEL,
    /** Checkbox: "set" does not mean a threshold but "counts as a reason". */
    BOOLEAN,
    ;

    val isNumeric: Boolean get() = this == INT || this == DOUBLE
}
