package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsMetric
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes

/**
 * The thresholds of **one** stage ([stage]) for **one** endpoint. Three rows per policy.
 *
 * One row per stage instead of column sets on the policy: a new stage costs one enum value instead of
 * a schema change, and the evaluator stays symmetric (it gets one row and answers yes or no).
 *
 * An unset threshold NEVER fires: `null` means "not counted", not "any value". A row without any
 * threshold cannot hit anyone even when [enabled]; the opposite default would react to every result.
 *
 * Several set thresholds are OR-ed: one crossed threshold is enough, because the metrics are different
 * views of the same player. For an AND, split it over two endpoints and use
 * [de.topicelite.admin_panel.enums.CheaterStatsBanTriggerMode].
 */
@Entity
@Table(
    name = "config_cheater_stats_threshold",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_cs_threshold_policy_stage", columnNames = ["policy_id", "stage"]),
    ],
)
class CheaterStatsThreshold(

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "policy_id", nullable = false)
    var policy: CheaterStatsEndpointPolicy? = null,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var stage: CheaterStatsActionStage = CheaterStatsActionStage.WARN,

    /**
     * Whether this stage is armed. Separate from "has thresholds" so a setup can be switched off
     * without losing the tuned values.
     */
    @Column(nullable = false)
    var enabled: Boolean = false,

    // ── checkUser ────────────────────────────────────────────────────────────
    /** Minimum number of server entries (after removing ignored servers). */
    @Column(name = "min_server_count")
    var minServerCount: Int? = null,

    /**
     * Minimum number of servers where the player holds an **incriminating role**.
     *
     * Stricter than [minServerCount]: most entries carry no meaning ("No Roles", "Member"), while a
     * customer role shows an actual purchase. Which roles count is set in
     * [CheaterStatsEndpointPolicy.flaggedRoleKeywords].
     */
    @Column(name = "min_flagged_server_count")
    var minFlaggedServerCount: Int? = null,

    // ── threadscore / ws ─────────────────────────────────────────────────────
    @Column(name = "min_threat_score")
    var minThreatScore: Int? = null,

    /**
     * A **maximum**, not a minimum: trust is inverted, a low value is the bad one. Matches when the
     * measured trust score is **less than or equal** to this value.
     */
    @Column(name = "max_trust_score")
    var maxTrustScore: Int? = null,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "min_risk_level")
    var minRiskLevel: CheaterStatsRiskLevel? = null,

    // ── acbans ───────────────────────────────────────────────────────────────
    @Column(name = "min_risk_score")
    var minRiskScore: Double? = null,

    /**
     * `summary.customerGuilds`: in how many cheat shops the player is listed as a **customer**.
     * Distinguishes "was in that Discord" from "bought there" without maintaining role names.
     */
    @Column(name = "min_customer_guilds")
    var minCustomerGuilds: Int? = null,

    @Column(name = "min_ban_count")
    var minBanCount: Int? = null,

    @Column(name = "min_active_ban_count")
    var minActiveBanCount: Int? = null,

    /** `summary.gameBans`: Steam game bans (not VAC). */
    @Column(name = "min_game_bans")
    var minGameBans: Int? = null,

    /**
     * `summary.hwidCount`: number of known hardware IDs. Many HWIDs on one identity usually mean
     * hardware spoofers.
     */
    @Column(name = "min_hwid_count")
    var minHwidCount: Int? = null,

    /** `acbans.steam.banInfo.VACBanned` as a reason on its own. */
    @Column(name = "on_vac_ban", nullable = false)
    var onVacBan: Boolean = false,

    // ── ws ───────────────────────────────────────────────────────────────────
    /** `ws.player.distinctServers`: banned on how many **different** servers. */
    @Column(name = "min_distinct_servers")
    var minDistinctServers: Int? = null,

    // ── ocean ────────────────────────────────────────────────────────────────
    /** `ocean.relatedAccounts`: number of linked alt accounts. */
    @Column(name = "min_related_accounts")
    var minRelatedAccounts: Int? = null,

    // ── checkMessages ────────────────────────────────────────────────────────
    @Column(name = "min_message_hits")
    var minMessageHits: Int? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Whether this stage can trigger anything at all. Display only; `CheaterStatsSignalEvaluator` does the real check. */
    val hasAnyThreshold: Boolean
        get() = minServerCount != null || minFlaggedServerCount != null || minThreatScore != null ||
            maxTrustScore != null || minRiskLevel != null || minRiskScore != null ||
            minCustomerGuilds != null || minBanCount != null || minActiveBanCount != null ||
            minGameBans != null || minHwidCount != null || onVacBan ||
            minDistinctServers != null || minRelatedAccounts != null || minMessageHits != null

    /** Armed **and** has at least one threshold: only then does anything happen. */
    val isArmed: Boolean get() = enabled && hasAnyThreshold

    // ── Bridge to the UI ─────────────────────────────────────────────────────
    // The config page renders fields from `CheaterStatsEndpoint.metrics` and does not know the Kotlin
    // names; the entity maps metric to field in exactly one place.

    /** The configured number for a metric, or `null` if unset. */
    fun numberFor(metric: CheaterStatsMetric): Number? = when (metric) {
        CheaterStatsMetric.SERVER_COUNT -> minServerCount
        CheaterStatsMetric.FLAGGED_SERVER_COUNT -> minFlaggedServerCount
        CheaterStatsMetric.THREAT_SCORE -> minThreatScore
        CheaterStatsMetric.TRUST_SCORE_MAX -> maxTrustScore
        CheaterStatsMetric.RISK_SCORE -> minRiskScore
        CheaterStatsMetric.CUSTOMER_GUILDS -> minCustomerGuilds
        CheaterStatsMetric.BAN_COUNT -> minBanCount
        CheaterStatsMetric.ACTIVE_BAN_COUNT -> minActiveBanCount
        CheaterStatsMetric.GAME_BANS -> minGameBans
        CheaterStatsMetric.HWID_COUNT -> minHwidCount
        CheaterStatsMetric.DISTINCT_SERVERS -> minDistinctServers
        CheaterStatsMetric.RELATED_ACCOUNTS -> minRelatedAccounts
        CheaterStatsMetric.MESSAGE_HITS -> minMessageHits
        CheaterStatsMetric.RISK_LEVEL, CheaterStatsMetric.VAC_BAN -> null
    }

    /** The configured risk level; only for [CheaterStatsMetric.RISK_LEVEL]. */
    fun levelFor(metric: CheaterStatsMetric): CheaterStatsRiskLevel? =
        if (metric == CheaterStatsMetric.RISK_LEVEL) minRiskLevel else null

    /** The checkbox state; only for [CheaterStatsMetric.VAC_BAN]. */
    fun flagFor(metric: CheaterStatsMetric): Boolean =
        if (metric == CheaterStatsMetric.VAC_BAN) onVacBan else false

    /**
     * Takes a value from the form.
     *
     * [raw] `null` or blank **clears** the threshold; that is the only way to remove one. An unreadable
     * value also becomes `null`: a stale old value would be worse than a visibly empty threshold.
     */
    fun apply(metric: CheaterStatsMetric, raw: String?) {
        val text = raw?.trim().orEmpty()
        val int = text.toIntOrNull()
        val dbl = text.replace(',', '.').toDoubleOrNull()

        when (metric) {
            CheaterStatsMetric.SERVER_COUNT -> minServerCount = int
            CheaterStatsMetric.FLAGGED_SERVER_COUNT -> minFlaggedServerCount = int
            CheaterStatsMetric.THREAT_SCORE -> minThreatScore = int
            CheaterStatsMetric.TRUST_SCORE_MAX -> maxTrustScore = int
            CheaterStatsMetric.RISK_SCORE -> minRiskScore = dbl
            CheaterStatsMetric.CUSTOMER_GUILDS -> minCustomerGuilds = int
            CheaterStatsMetric.BAN_COUNT -> minBanCount = int
            CheaterStatsMetric.ACTIVE_BAN_COUNT -> minActiveBanCount = int
            CheaterStatsMetric.GAME_BANS -> minGameBans = int
            CheaterStatsMetric.HWID_COUNT -> minHwidCount = int
            CheaterStatsMetric.DISTINCT_SERVERS -> minDistinctServers = int
            CheaterStatsMetric.RELATED_ACCOUNTS -> minRelatedAccounts = int
            CheaterStatsMetric.MESSAGE_HITS -> minMessageHits = int
            CheaterStatsMetric.RISK_LEVEL -> minRiskLevel = CheaterStatsRiskLevel.fromApi(text)
            CheaterStatsMetric.VAC_BAN -> onVacBan = text.equals("true", ignoreCase = true)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsThreshold) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
