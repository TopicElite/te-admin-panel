package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Status of a faction alliance.
 *
 * SUBMITTED = requested, not yet decided.
 * ACTIVE    = approved and running.
 * ENDED     = expired regularly or ended by mutual agreement.
 * REVOKED   = dissolved by the faction team (e.g. a breach of the terms).
 *
 * SUBMITTED and ACTIVE count as "open": only one of them may exist between two factions at a time
 * (`FactionAllianceRepository.existsOpenBetween`).
 */
enum class AllianceStatus(val color: String) : Translatable {
    SUBMITTED("#3b82f6"),
    ACTIVE("#34d399"),
    ENDED("#94a3b8"),
    REVOKED("#ef4444");

    override val labelKey: String get() = "faction.alliance-status.${name.lowercase()}"
}
