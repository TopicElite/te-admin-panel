package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Section of a roadmap item; the four public ones in the order of the Discord post.
 * [displayName] is the heading in the Discord post and on the website (stays German); the panel uses [labelKey].
 */
enum class RoadmapSection(val displayName: String, val public: Boolean) : Translatable {
    RELEASE_PLANNED("Release geplant", true),
    TESTING("Im Testing", true),
    IN_PROGRESS("In Progress", true),
    PLANNING("In Planung", true),
    HIDDEN("Ausgeblendet", false),
    RELEASED("Erschienen", false),
    REMOVED("Entfernt", false),
    ;

    override val labelKey: String get() = "deploy.roadmap-section." + name.lowercase().replace('_', '-')
}
