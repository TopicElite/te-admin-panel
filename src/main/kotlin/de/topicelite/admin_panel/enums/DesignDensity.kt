package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Display density of the panel, chosen per WebUser.
 *
 * The lowercase enum name becomes `data-density` on the `<html>` element and switches the row height
 * and padding tokens there. [COMFORTABLE] is the default.
 *
 * Meant for long tables: [COMPACT] fits more rows on screen without touching the font size, so
 * readability is not the price. Spacing that carries meaning (dividers, card separation) deliberately
 * does not depend on it.
 */
enum class DesignDensity : Translatable {
    COMFORTABLE,
    COMPACT,
    ;

    override val labelKey: String get() = "design.density." + name.lowercase()
    val descriptionKey: String get() = "$labelKey.description"
}
