package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsCheckMode
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.hibernate.Length

/**
 * What happens with **one** CheaterStats endpoint: whether it runs and when. One row per endpoint; the
 * consequences of a hit live per [CheaterStatsActionStage] in [thresholds].
 *
 * A separate table instead of columns on `config_cheater_stats`: a new endpoint needs only one enum value
 * (the row is seeded on read and the template renders it via `th:each`) instead of dozens of columns and
 * `@RequestParam`s in the save route.
 */
@Entity
@Table(
    name = "config_cheater_stats_endpoint",
    uniqueConstraints = [UniqueConstraint(name = "uk_cs_policy_endpoint", columnNames = ["endpoint"])],
)
class CheaterStatsEndpointPolicy(

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var endpoint: CheaterStatsEndpoint,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var mode: CheaterStatsCheckMode = CheaterStatsCheckMode.DISABLED,

    /**
     * The three stages with their thresholds: [CheaterStatsActionStage.WARN],
     * [CheaterStatsActionStage.BLOCK_CONNECT], [CheaterStatsActionStage.BAN].
     *
     * `EAGER` because the policies are read in the connect path and passed to the stateless evaluator
     * **outside** the session, where lazy access fails.
     *
     * `Set` instead of `List` is required: with the three `@ElementCollection` fields below Hibernate
     * would otherwise load several EAGER bags and throw `MultipleBagFetchException`.
     */
    @OneToMany(mappedBy = "policy", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.EAGER)
    var thresholds: MutableSet<CheaterStatsThreshold> = mutableSetOf(),

    /**
     * Roles that make a `checkUser` entry **incriminating** (substring match, case-insensitive).
     *
     * When set, it is an **allow list**: only entries with such a role count for `minFlaggedServerCount`.
     * When empty, [neutralRoleKeywords] decides; when both are empty, every entry counts.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "config_cheater_stats_flagged_roles",
        joinColumns = [JoinColumn(name = "policy_id")],
    )
    @Column(name = "keyword")
    var flaggedRoleKeywords: MutableSet<String> = mutableSetOf(),

    /**
     * Roles without meaning (`member`, `verified`, `no roles`).
     *
     * Only effective while [flaggedRoleKeywords] is empty, then as a **deny list**: an entry whose roles
     * are all listed here counts as clean. A player without any role carries the role "No Roles" in the data.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "config_cheater_stats_neutral_roles",
        joinColumns = [JoinColumn(name = "policy_id")],
    )
    @Column(name = "keyword")
    var neutralRoleKeywords: MutableSet<String> = mutableSetOf(),

    /**
     * Keywords for `checkMessages`. Deliberately **global** and not chosen per check, otherwise anyone
     * with check rights could bypass the rule by searching for something harmless (same reasoning as
     * `TwitchNotifyConfig.titleWhitelist`).
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "config_cheater_stats_endpoint_keywords",
        joinColumns = [JoinColumn(name = "policy_id")],
    )
    @Column(name = "keyword")
    var messageKeywords: MutableSet<String> = mutableSetOf(),

    @Column(length = Length.LONG32)
    var notes: String? = null,

    // ────────────────────────────────────────────────────────────────────────
    // Legacy fields from before the stages, ONLY FOR MIGRATION.
    //
    // `CheaterStatsPolicyService.ensureStages()` reads them once to create the three stage rows; nothing
    // evaluates them afterwards. The columns are `NOT NULL` without default: removing them from the entity
    // without an accompanying `ALTER TABLE` would make every INSERT of a new policy row fail.
    // ────────────────────────────────────────────────────────────────────────

    @Column(name = "blocks_connect", nullable = false)
    var legacyBlocksConnect: Boolean = false,

    @Column(name = "auto_ban_enabled", nullable = false)
    var legacyAutoBanEnabled: Boolean = false,

    @Column(name = "min_server_count")
    var legacyMinServerCount: Int? = null,

    @Column(name = "min_threat_score")
    var legacyMinThreatScore: Int? = null,

    @Column(name = "min_risk_score")
    var legacyMinRiskScore: Double? = null,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "min_risk_level")
    var legacyMinRiskLevel: CheaterStatsRiskLevel? = null,

    @Column(name = "min_ban_count")
    var legacyMinBanCount: Int? = null,

    @Column(name = "min_active_ban_count")
    var legacyMinActiveBanCount: Int? = null,

    @Column(name = "ban_on_vac_ban", nullable = false)
    var legacyBanOnVacBan: Boolean = false,

    @Column(name = "min_message_hits")
    var legacyMinMessageHits: Int? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** The thresholds of a stage, or `null` if the row does not exist (yet). */
    fun threshold(stage: CheaterStatsActionStage): CheaterStatsThreshold? =
        thresholds.firstOrNull { it.stage == stage }

    /** Stages that are armed **and** have a threshold, most severe first. */
    val armedStages: List<CheaterStatsActionStage>
        get() = CheaterStatsActionStage.bySeverityDesc.filter { threshold(it)?.isArmed == true }

    /** Whether this endpoint can trigger anything at the moment. Display only. */
    val hasAnyArmedStage: Boolean get() = armedStages.isNotEmpty()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsEndpointPolicy) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
