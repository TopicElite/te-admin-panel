package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Kategorie eines Changelog-Eintrags — ordnet die Änderung dem Web-Panel, dem IC-Menü oder
 * einer übergreifenden Ankündigung zu.
 *
 * [accentVar] ist die CSS-Variable für die Badge-Farbe auf der Changelog-Seite und im Popup;
 * theme-abhängig (dunkelt im Light-Mode automatisch ab).
 */
enum class ChangelogCategory(val accentVar: String) : Translatable {
    PANEL("--accent-blue"),
    IC_MENU("--accent-teal"),
    GENERAL("--accent-purple"),
    ;

    override val labelKey: String get() = "deploy.changelog-category." + name.lowercase().replace('_', '-')
}
