package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.*
import java.time.LocalDateTime

/**
 * Mirror of `GET /v2/apikeystats`: what CheaterStats knows about our key. Exactly one row (pattern of
 * [CheaterStatsConfig]).
 *
 * The endpoint costs **0 tokens**, so it may run often (every 15 minutes). It is the only reliable source
 * for "how much is left"; our own count in [CheaterStatsUsageDaily] only knows what **this panel** used.
 * A gap between [tokensUsed] and our own sum means someone else uses the same key or the enum price list
 * is outdated, which is why the usage page shows both side by side.
 */
@Entity
@Table(name = "cheater_stats_key_status")
class CheaterStatsKeyStatus(

    @Column(name = "plan_name", length = 100)
    var planName: String? = null,

    /** E.g. `monthly`; determines what [tokensResetAt] refers to. */
    @Column(name = "token_mode", length = 50)
    var tokenMode: String? = null,

    @Column(name = "tokens_used")
    var tokensUsed: Int? = null,

    @Column(name = "tokens_limit")
    var tokensLimit: Int? = null,

    @Column(name = "tokens_remaining")
    var tokensRemaining: Int? = null,

    @Column(name = "usage_percent")
    var usagePercent: Double? = null,

    @Column(name = "tokens_reset_at")
    var tokensResetAt: LocalDateTime? = null,

    @Column(name = "plan_expires_at")
    var planExpiresAt: LocalDateTime? = null,

    /** May be `null`: not every key has its own expiry date. */
    @Column(name = "key_expires_at")
    var keyExpiresAt: LocalDateTime? = null,

    /** Last successful fetch; otherwise stale values could not be recognized. */
    @Column(name = "fetched_at")
    var fetchedAt: LocalDateTime? = null,

    /** Last failed fetch; the card then points out outdated numbers. */
    @Column(name = "last_error", length = 500)
    var lastError: String? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /**
     * Effective expiry of the access: the key's, otherwise the plan's. Replaces the manually maintained
     * `CheaterStatsConfig.tokenExpiresAt` as source, since a manual entry inevitably drifts.
     */
    val effectiveExpiry: LocalDateTime? get() = keyExpiresAt ?: planExpiresAt

    /** Numbers older than 2 hours count as stale (the scheduler runs every 15 min). */
    val isStale: Boolean
        get() = fetchedAt?.isBefore(utcNow().minusHours(2)) ?: true

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsKeyStatus) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
