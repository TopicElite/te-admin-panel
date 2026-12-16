package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Workflow-Status einer Panel-gepflegten Definition (Items/Shops/Crafting/…).
 *
 * DRAFT     = gespeichert, noch nicht auf Dev generiert.
 * TESTING   = per „Auf Dev generieren" auf den Dev-Server geschrieben (wird getestet).
 * REVIEW    = veröffentlicht → Deploy-Anfrage erstellt, wartet auf Transfer nach Prod.
 * PUBLISHED = auf Prod transferiert (live).
 *
 * Die Inventar-Seiten zeigen [labelKey] (`inventory.state.*`); [displayName] ist der alte deutsche Name, den die
 * Garagen-Seiten des Skript-Moduls noch zeigen.
 */
enum class PublishState(val displayName: String, val color: String, override val labelKey: String) : Translatable {
    DRAFT("Entwurf", "#94a3b8", "inventory.state.draft"),
    TESTING("Testing", "#3b82f6", "inventory.state.testing"),
    REVIEW("Review", "#a78bfa", "inventory.state.review"),
    PUBLISHED("Published", "#34d399", "inventory.state.published"),
}
