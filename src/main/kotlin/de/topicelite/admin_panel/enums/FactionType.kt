package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Alignment of a faction. Drives only filters and badge colour, no logic.
 *
 * Illegal factions usually have **no** FiveM job (the game DB has no gang table); their members are
 * linked manually (`FactionMember`).
 *
 * [displayName] stays German for the faction log.
 */
enum class FactionType(val displayName: String, val color: String) : Translatable {
    LEGAL("Legal", "#34d399"),
    ILLEGAL("Illegal", "#ef4444"),
    NEUTRAL("Neutral", "#94a3b8");

    override val labelKey: String get() = "faction.type.${name.lowercase()}"
}
