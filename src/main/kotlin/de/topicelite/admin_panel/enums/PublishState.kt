package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Workflow state of a definition maintained in the panel (items/shops/crafting/…).
 *
 * DRAFT     = saved, not yet generated on the test server.
 * TESTING   = written to the test server via "generate on dev" (being tested).
 * REVIEW    = published: deploy request created, waiting for the transfer to live.
 * PUBLISHED = transferred to the live server.
 *
 * The inventory pages show [labelKey] (`inventory.state.*`); [displayName] is the German name the
 * garage pages of the script module still show.
 */
enum class PublishState(val displayName: String, val color: String, override val labelKey: String) : Translatable {
    DRAFT("Entwurf", "#94a3b8", "inventory.state.draft"),
    TESTING("Testing", "#3b82f6", "inventory.state.testing"),
    REVIEW("Review", "#a78bfa", "inventory.state.review"),
    PUBLISHED("Published", "#34d399", "inventory.state.published"),
}
