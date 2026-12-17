package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Accent colour of the panel, chosen per WebUser.
 *
 * The lowercase enum name becomes `data-accent` on the `<html>` element; the actual colour values
 * (`--accent`, derived shades via `color-mix()`) live only in `static/css/main.css`. [swatchHex] is
 * ONLY for the preview tiles on `/profile/design` and must match the CSS value.
 *
 * [PANEL] is the default: the accent colour from Settings → Appearance.
 */
enum class DesignAccent(val swatchHex: String) : Translatable {
    PANEL("#9fb0c6"),
    CRIMSON("#ff2d2d"),
    BLUE("#60a5fa"),
    GREEN("#4ade80"),
    PURPLE("#c084fc"),
    ORANGE("#fb923c"),
    TEAL("#2dd4bf"),
    PINK("#f472b6"),
    YELLOW("#fbbf24"),
    ;

    override val labelKey: String get() = "design.accent." + name.lowercase()
}
