package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Category of a changelog entry: web panel, IC menu or a general announcement.
 *
 * [accentVar] is the CSS variable for the badge colour on the changelog page and in the popup;
 * it depends on the theme (darkens automatically in light mode).
 */
enum class ChangelogCategory(val accentVar: String) : Translatable {
    PANEL("--accent-blue"),
    IC_MENU("--accent-teal"),
    GENERAL("--accent-purple"),
    ;

    override val labelKey: String get() = "deploy.changelog-category." + name.lowercase().replace('_', '-')
}
