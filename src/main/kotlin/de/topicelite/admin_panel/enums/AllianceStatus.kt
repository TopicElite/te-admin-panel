package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Status eines Fraktions-Bündnisses.
 *
 * SUBMITTED = beantragt, noch nicht entschieden.
 * ACTIVE       = genehmigt und läuft.
 * ENDED     = regulär ausgelaufen / einvernehmlich beendet.
 * REVOKED  = vom Fraktionsteam aufgelöst (z. B. Verstoß gegen die Bedingungen).
 *
 * SUBMITTED und ACTIVE gelten als „offen" — zwischen zwei Fraktionen darf davon nur eines
 * gleichzeitig existieren (`FactionAllianceRepository.existsOpenBetween`).
 */
enum class AllianceStatus(val color: String) : Translatable {
    SUBMITTED("#3b82f6"),
    ACTIVE("#34d399"),
    ENDED("#94a3b8"),
    REVOKED("#ef4444");

    override val labelKey: String get() = "faction.alliance-status.${name.lowercase()}"
}
