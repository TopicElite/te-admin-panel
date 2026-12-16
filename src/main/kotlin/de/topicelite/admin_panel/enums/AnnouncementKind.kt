package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/** Art einer öffentlichen Fraktions-Bekanntmachung (der Text, der nach außen geht). Name im Panel über [labelKey]. */
enum class AnnouncementKind(val color: String) : Translatable {
    FOUNDING("#3b82f6"),
    WARN("#e69138"),
    DISSOLUTION("#ef4444"),
    ALLIANCE("#a78bfa"),
    OTHER("#94a3b8");

    override val labelKey: String get() = "faction.announcement-kind.${name.lowercase()}"
}
