package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate

/**
 * Token usage per **day, endpoint and source**.
 *
 * Same pattern as [TicketMessageDailyCount] and for the same reason: a log per call would be one row per
 * player connect, tens of thousands a month, and no evaluation needs single values. Weeks and months break
 * on day boundaries anyway, so the daily counter is exact. "Who clicked" is kept on
 * [CheaterStatsSnapshot.triggeredBy] of the single request.
 *
 * The split by [source] shows whether the quota is used up by the automatic connect check or by manual
 * panel checks.
 */
@Entity
@Table(
    name = "cheater_stats_usage_daily",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_cs_usage_day", columnNames = ["usage_date", "endpoint", "source"])
    ],
)
class CheaterStatsUsageDaily(

    @Column(name = "usage_date", nullable = false)
    var usageDate: LocalDate,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var endpoint: CheaterStatsEndpoint,

    /** `connect` | `panel` | `scheduler`. */
    @Column(nullable = false, length = 20)
    var source: String,

    @Column(name = "call_count", nullable = false)
    var callCount: Int = 0,

    /** Sum of token costs; do **not** compute `callCount * tokenCost`, see the enum KDoc. */
    @Column(name = "token_cost", nullable = false)
    var tokenCost: Int = 0,

    /** Failed calls. Counted because they may cost quota too. */
    @Column(name = "error_count", nullable = false)
    var errorCount: Int = 0,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsUsageDaily) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
