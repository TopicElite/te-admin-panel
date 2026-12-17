package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import org.hibernate.Length

/**
 * The result of **one** CheaterStats request for **one** player.
 *
 * One table for all endpoints: the response formats are read and displayed, never joined. Only what ban
 * thresholds and sorting need is a column of its own ([threatScore] … [vacBanned]); everything else stays
 * in [rawJson], immune to provider schema changes and kept as evidence.
 *
 * `cheater_stats_entries` stays alongside as the **normalized** hit store for `checkUser` (servers + roles,
 * one row per player and server) and carries the ban fallback when the API is down.
 *
 * A **clean** result also writes a snapshot (`found = false`, `hitCount = 0`), so "last check" is known
 * for players without hits too.
 */
@Entity
@Table(
    name = "cheater_stats_snapshots",
    indexes = [
        Index(name = "idx_cs_snapshot_user_endpoint", columnList = "user_id,endpoint,fetched_at"),
        Index(name = "idx_cs_snapshot_fetched", columnList = "fetched_at"),
    ],
)
class CheaterStatsSnapshot(

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    var user: User,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var endpoint: CheaterStatsEndpoint,

    /** The value sent: Discord ID, license or name (free choice for `ws`). */
    @Column(name = "query_value", nullable = false, length = 200)
    var queryValue: String,

    /** `checkMessages` only: the keyword searched for. */
    @Column(name = "query_keyword", length = 200)
    var queryKeyword: String? = null,

    @Column(name = "fetched_at", nullable = false)
    var fetchedAt: LocalDateTime = utcNow(),

    /** Whether the API found anything about the player. */
    @Column(nullable = false)
    var found: Boolean = false,

    /** Number of findings: servers, messages or bans, depending on the endpoint. */
    @Column(name = "hit_count", nullable = false)
    var hitCount: Int = 0,

    /**
     * Price **at request time**, not looked up from the enum, so the usage history stays correct when
     * CheaterStats changes its price list.
     */
    @Column(name = "token_cost", nullable = false)
    var tokenCost: Int = 0,

    /** `connect` | `panel` | `scheduler`, same pattern as `ImmigrationLog.source`. */
    @Column(nullable = false, length = 20)
    var source: String = "connect",

    /** Who triggered the check; `null` for connect and scheduler. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triggered_by_id")
    var triggeredBy: WebUser? = null,

    // ── Metrics: nullable, filled per endpoint ───────────────────────────────
    /** `threadscore` or `ws.player.threatScore`. */
    @Column(name = "threat_score")
    var threatScore: Int? = null,

    @Column(name = "trust_score")
    var trustScore: Int? = null,

    @Column(name = "confidence")
    var confidence: Int? = null,

    /** `acbans.summary.riskScore`; a Double because the API returns decimals. */
    @Column(name = "risk_score")
    var riskScore: Double? = null,

    /** Normalized to upper case so comparisons do not fail on spelling. */
    @Column(name = "risk_level", length = 32)
    var riskLevel: String? = null,

    @Column(name = "ban_count_total")
    var banCountTotal: Int? = null,

    @Column(name = "ban_count_active")
    var banCountActive: Int? = null,

    @Column(name = "vac_banned")
    var vacBanned: Boolean? = null,

    /**
     * `acbans.summary.customerGuilds`: in how many cheat shops the player is listed as a **customer**.
     * Distinguishes "was in that Discord" from "bought there".
     */
    @Column(name = "customer_guilds")
    var customerGuilds: Int? = null,

    /** `acbans.summary.serversVisited`. */
    @Column(name = "servers_visited")
    var serversVisited: Int? = null,

    /** `acbans.summary.gameBans`: Steam game bans, separate from VAC. */
    @Column(name = "game_bans")
    var gameBans: Int? = null,

    /** `acbans.summary.hwidCount`: number of known hardware IDs. */
    @Column(name = "hwid_count")
    var hwidCount: Int? = null,

    /** `ws.player.distinctServers`: banned on how many different servers. */
    @Column(name = "distinct_servers")
    var distinctServers: Int? = null,

    /** `ocean.relatedAccounts`: number of linked alt accounts. */
    @Column(name = "related_accounts")
    var relatedAccounts: Int? = null,

    /**
     * `checkUser`: how many of the [hitCount] servers carry an **incriminating role**.
     *
     * Computed at request time with the role keywords **valid then**, a snapshot like [tokenCost]. Changing
     * the keyword lists does not rewrite old snapshots, so a ban reason always shows the number that
     * triggered the ban.
     */
    @Column(name = "flagged_server_count")
    var flaggedServerCount: Int? = null,

    /**
     * The full response. `LONGTEXT`, but capped by the service at about 60,000 characters so a runaway
     * response cannot blow up a row.
     */
    @Column(name = "raw_json", length = Length.LONG32)
    var rawJson: String? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsSnapshot) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
