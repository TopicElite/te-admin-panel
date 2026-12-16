package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/** Kind of change of a deploy request. [displayName] goes into Discord and the API, panel pages show [labelKey]. */
enum class DeployChangeType(val emoji: String, val displayName: String) : Translatable {
    NEW("🆕", "Neu"),
    CHANGED("✏️", "Geändert"),
    REMOVED("❌", "Entfernt"),
    FIX("🔧", "Fix");

    override val labelKey: String get() = "deploy.change-type." + name.lowercase()
}
