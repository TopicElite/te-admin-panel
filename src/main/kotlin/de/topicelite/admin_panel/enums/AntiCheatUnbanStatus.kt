package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Outcome of lifting a panel ban **at WaveShield**.
 *
 * [NOT_FOUND] vs. [FAILED] relies on the answer of `te_staff:anticheatUnban`: `unbanPlayer` returns
 * `false` when WaveShield does not know the ban id (usually already lifted in the WaveShield dashboard).
 * A real failure arrives as a Lua error (`No such export unbanPlayer` while WaveShield restarts) or as
 * an HTTP error and is retryable.
 */
enum class AntiCheatUnbanStatus(override val labelKey: String, val retryable: Boolean) : Translatable {
    /** WaveShield lifted the ban. */
    OK("user.anticheat-unban.ok", false),
    /** WaveShield does not know the ban id (any more), usually already lifted in its dashboard. */
    NOT_FOUND("user.anticheat-unban.not-found", false),
    /** Not delivered or rejected. The player is **still banned** at WaveShield. */
    FAILED("user.anticheat-unban.failed", true),
    /** The ban has no WaveShield id (or is a ban evasion copy); only the panel counts. */
    NO_ID("user.anticheat-unban.no-id", false),
    /** Mass unban: not sent yet. */
    PENDING("user.anticheat-unban.pending", false),
}
