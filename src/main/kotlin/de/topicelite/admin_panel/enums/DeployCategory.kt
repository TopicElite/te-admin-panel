package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Category of a deploy request. [displayName] is the German heading of the Discord changelog post, the website and
 * the API (`categoryName`) and is read back by `ChangelogPostParser`; panel pages show [labelKey].
 */
enum class DeployCategory(val emoji: String, val displayName: String) : Translatable {
    MAPS("🗺️", "Maps"),
    VEHICLE("🚗", "Fahrzeuge"),
    CLOTHING("👕", "Kleidung"),
    SCRIPT("🖥️", "Skripts");

    override val labelKey: String get() = "deploy.category." + name.lowercase()
}
