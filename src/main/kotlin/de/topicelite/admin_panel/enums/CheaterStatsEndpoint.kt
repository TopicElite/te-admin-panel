package de.topicelite.admin_panel.enums

/**
 * The endpoints of the CheaterStats API v2 with their token costs.
 *
 * Docs: https://docs.cheaterstats.cc/docs. The prices are mirrored here so the panel knows the cost
 * **before** a call (budget check) and can record it **after** the call.
 *
 * ⚠️ [tokenCost] copies a third-party price list; if CheaterStats changes its prices, this number is
 * silently wrong. That is why every snapshot records the price **at call time** instead of looking it up
 * later, otherwise a price change would rewrite the whole usage history. `apikeystats` (free) is the
 * cross-check: if our sum differs from `tokensUsed`, either the price list is stale or someone else
 * uses the same key.
 */
enum class CheaterStatsEndpoint(
    val displayName: String,
    /** Path relative to the base URL, without a leading slash. */
    val path: String,
    /** Name of the query parameter carrying the identity looked up. */
    val queryParam: String,
    val tokenCost: Int,
    /** false = never yields a ban signal (administrative query only). */
    val supportsBanSignal: Boolean = true,
    /**
     * The metrics this endpoint returns, and therefore the ones configurable as thresholds.
     *
     * ⚠️ This list **must** match the corresponding branch in `CheaterStatsSignalEvaluator.match`.
     * It drives what the configuration page offers; a metric listed here but missing there would be
     * a field without effect.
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

    /** `apikeystats` is the only free endpoint. */
    val isFree: Boolean get() = tokenCost == 0

    val isConfigurable: Boolean get() = metrics.isNotEmpty()

    /** [displayName] stays German because it appears in ban reasons, Discord messages and stored errors. */
    override val labelKey: String get() = "user.cs.endpoint." + name.lowercase().replace('_', '-')
}
