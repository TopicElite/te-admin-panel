package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Akzentfarbe des Panels, je WebUser waehlbar.
 *
 * Der Enum-Name landet kleingeschrieben als `data-accent` am `<html>`-Element; die tatsaechlichen
 * Farbwerte (`--accent`, abgeleitete Toene via `color-mix()`) stehen ausschliesslich in
 * `static/css/main.css` — [swatchHex] dient NUR den Vorschau-Kacheln auf `/profile/design`
 * und muss mit dem CSS-Wert uebereinstimmen.
 *
 * [PANEL] ist der Default: die Akzentfarbe aus Einstellungen → Erscheinungsbild.
 * Name auf der Seite: Nachricht `design.accent.<name>`.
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
