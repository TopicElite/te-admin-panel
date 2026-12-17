package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.CheaterStatsBanTriggerMode
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime

@Entity
@Table(name = "config_cheater_stats")
class CheaterStatsConfig(
    // Address, token and on/off are settings (`CheaterStatsConnection`, Settings → Integrations).

    /**
     * Manually maintained expiry date, only an **override**: the reliable source is
     * `CheaterStatsKeyStatus.effectiveExpiry` from `apikeystats`, which costs nothing and does not drift.
     */
    var tokenExpiresAt: LocalDateTime? = null,

    /** Global **kill switch** for auto-bans; AND-ed with the flag of the respective policy. */
    var autoBanEnabled: Boolean = true,

    /**
     * Maximum cost per endpoint allowed to run **automatically on connect**.
     *
     * The actual guard against the 25-token endpoints: `acbans` and `ws` drop out at selection and the
     * config UI greys out "automatic on connect" for them. Running them automatically requires a
     * **deliberate** budget increase instead of an accidentally changed dropdown.
     */
    @Column(name = "connect_token_budget", nullable = false)
    var connectTokenBudget: Int = 5,

    /**
     * Time budget for **all** CheaterStats calls of one connect, in milliseconds. Once used up, the
     * remaining endpoints are skipped, so the check time does not grow with the number of endpoints
     * while the player waits in the deferral screen.
     */
    @Column(name = "connect_check_budget_ms", nullable = false)
    var connectCheckBudgetMs: Int = 6000,

    /** Daily token limit; `0` = unlimited. Exceeded ⇒ **fail-open**, never block players. */
    @Column(name = "daily_token_budget", nullable = false)
    var dailyTokenBudget: Int = 0,

    /**
     * Minimum gap between two CheaterStats calls, in milliseconds. `0` = no throttle.
     *
     * Guards against **their** rate limit, not our costs (see `CheaterStatsThrottle`). Stored in the DB
     * because CheaterStats does not document its limit; the right value can only be found in operation.
     *
     * ⚠️ The DB default (400, in the Liquibase changelog) matters: `0` means "no throttle".
     */
    @Column(name = "min_request_interval_ms", nullable = false)
    var minRequestIntervalMs: Int = 400,

    /**
     * How long a result is reused on connect, in minutes. `0` = off.
     *
     * Affects **only** the stage "automatic on connect": reconnecting within this window does not query
     * again, which keeps reconnect waves away from the rate limit.
     *
     * ⚠️ Skipped does **not** mean unchecked: a security ban from the previous check still applies
     * (`hasActiveSecurityBan`). Only fresh data is missing for the window, hence deliberately small.
     *
     * DB default 10 in the Liquibase changelog, for the same reason as [minRequestIntervalMs].
     */
    @Column(name = "recheck_cooldown_minutes", nullable = false)
    var recheckCooldownMinutes: Int = 10,

    /** Below this remaining quota only manual checks run. */
    @Column(name = "reserve_tokens", nullable = false)
    var reserveTokens: Int = 500,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "ban_trigger_mode", nullable = false)
    var banTriggerMode: CheaterStatsBanTriggerMode = CheaterStatsBanTriggerMode.ANY_SIGNAL,

    /** Only effective with [CheaterStatsBanTriggerMode.MIN_SIGNAL_COUNT]. */
    @Column(name = "min_signal_count", nullable = false)
    var minSignalCount: Int = 1,

    @ElementCollection(fetch = FetchType.EAGER)
    var ignoredServerIds: MutableSet<String> = mutableSetOf(),

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsConfig) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
