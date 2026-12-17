package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Colour scheme of the panel, chosen per WebUser.
 *
 * The lowercase enum name becomes `data-theme` on the `<html>` element; the CSS hangs the matching
 * design tokens on it (`:root[data-theme="light"]` etc.). [PURE_BLACK] is the default.
 */
enum class DesignTheme : Translatable {
    LIGHT,
    DARK,
    PURE_BLACK,
    ;

    override val labelKey: String get() = "design.theme." + name.lowercase().replace('_', '-')
    val descriptionKey: String get() = "$labelKey.description"
}
