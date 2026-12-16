package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Ausrichtung einer Fraktion. Steuert nur Filter und Badge-Farbe, keine Logik.
 *
 * Illegale Fraktionen haben in der Regel **keinen** FiveM-Job (eine Gang-Tabelle gibt es in der
 * Game-DB nicht) — ihre Mitglieder werden manuell verknüpft (`FactionMember`).
 *
 * Name im Panel über [labelKey]; [displayName] bleibt deutsch für das Fraktions-Protokoll.
 */
enum class FactionType(val displayName: String, val color: String) : Translatable {
    LEGAL("Legal", "#34d399"),
    ILLEGAL("Illegal", "#ef4444"),
    NEUTRAL("Neutral", "#94a3b8");

    override val labelKey: String get() = "faction.type.${name.lowercase()}"
}
