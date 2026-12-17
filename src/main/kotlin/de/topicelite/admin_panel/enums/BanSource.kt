package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Where a panel ban comes from. **Not stored** but derived from the existing columns
 * (`BanMassRevokeService.classify`), so the classification applies to all old bans without a backfill.
 *
 * Only [ANTICHEAT], [SECURITY] and [TXADMIN] are selectable in the mass unban. [STAFF] is protected
 * and only shows up there as "left untouched".
 */
enum class BanSource(override val labelKey: String, val massRevocable: Boolean) : Translatable {
    /** Issued by WaveShield itself (creator = bot, reason ends with `Durchgeführt vom AntiCheat`). */
    ANTICHEAT("mass-unban.source.anticheat", true),
    /** Automatic security ban (account age, CheaterStats). */
    SECURITY("mass-unban.source.security", true),
    /** Taken over from txAdmin. */
    TXADMIN("mass-unban.source.txadmin", true),
    /** Historical WaveShield import ("WaveShield Import"). */
    IMPORT("mass-unban.source.import", false),
    /** Ban evasion copy: always lifted together with its original, never selected on its own. */
    EVASION_COPY("mass-unban.source.evasion-copy", false),
    /** Issued by a team member in the panel. Never part of a mass unban. */
    STAFF("mass-unban.source.staff", false),
}
