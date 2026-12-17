package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import org.hibernate.Length

/**
 * An error of the CheaterStats API, recorded so it can be passed on to the provider.
 *
 * One row per error pattern, not per call: during an outage a row per call would flood the table. Errors
 * are merged on `(endpoint, errorType, httpStatus)` within a rolling window and [occurrenceCount] is
 * incremented, which is also the first thing support asks: "how often, since when?"
 *
 * ⚠️ [requestUrl] is stored **redacted**. The token is in the header, but the query contains Discord IDs
 * and the URL ends up in the panel and in a Discord message, so whatever is written here is effectively
 * public.
 */
@Entity
@Table(
    name = "cheater_stats_api_errors",
    indexes = [
        Index(name = "idx_cs_error_dedup", columnList = "endpoint,error_type,http_status,last_occurred_at"),
        Index(name = "idx_cs_error_last", columnList = "last_occurred_at"),
    ],
)
class CheaterStatsApiError(

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var endpoint: CheaterStatsEndpoint,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "error_type", nullable = false)
    var errorType: CheaterStatsErrorType,

    /** `null` on timeout/connection refused: there never was an HTTP response. */
    @Column(name = "http_status")
    var httpStatus: Int? = null,

    @Column(nullable = false, length = 500)
    var message: String = "",

    /** Response body, capped; the actual evidence for CheaterStats support. */
    @Column(name = "response_body", length = Length.LONG32)
    var responseBody: String? = null,

    /** Called URL **without** credentials (see class KDoc). */
    @Column(name = "request_url", length = 500)
    var requestUrl: String? = null,

    /** The queried value (Discord ID, license, name), for reproduction by the provider. */
    @Column(name = "query_value", length = 200)
    var queryValue: String? = null,

    /** Affected player, if the error occurred during a specific check. */
    @Column(name = "affected_discord_id")
    var affectedDiscordId: Long? = null,

    @Column(name = "first_occurred_at", nullable = false)
    var firstOccurredAt: LocalDateTime = utcNow(),

    @Column(name = "last_occurred_at", nullable = false)
    var lastOccurredAt: LocalDateTime = utcNow(),

    @Column(name = "occurrence_count", nullable = false)
    var occurrenceCount: Int = 1,

    /** `connect` | `panel` | `scheduler`, same pattern as `ImmigrationLog.source`. */
    @Column(nullable = false, length = 20)
    var source: String = "connect",

    /** Who triggered the check; `null` for connect and scheduler. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triggered_by_id")
    var triggeredBy: WebUser? = null,

    /** Set once someone reported the error to CheaterStats. */
    @Column(name = "acknowledged_at")
    var acknowledgedAt: LocalDateTime? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "acknowledged_by_id")
    var acknowledgedBy: WebUser? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Done = reported to the provider. Informational only, suppresses no notifications. */
    val acknowledged: Boolean get() = acknowledgedAt != null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsApiError) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
