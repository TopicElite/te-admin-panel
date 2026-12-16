package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Abschnitt eines Roadmap-Punkts. Die vier öffentlichen in der Reihenfolge des Discord-Posts.
 * [displayName] ist die Überschrift im Discord-Post und auf der Website (bleibt deutsch), im Panel gilt [labelKey].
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
