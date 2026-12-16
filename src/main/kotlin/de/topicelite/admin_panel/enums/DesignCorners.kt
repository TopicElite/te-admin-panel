package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Kantenstil des Panels, je WebUser waehlbar.
 *
 * Der Enum-Name landet kleingeschrieben als `data-corners` am `<html>`-Element und setzt dort
 * die `--radius-*`-Tokens um. [SHARP] ist der Default (bisheriges Aussehen, alle Radien auf 0).
 *
 * Runde Elemente wie Avatare nutzen weiterhin fest `border-radius: 50%` und sind bewusst
 * nicht an diese Einstellung gekoppelt. Texte: `design.corners.<name>` und `….description`.
 */
enum class DesignCorners : Translatable {
    SHARP,
    ROUNDED,
    ;

    override val labelKey: String get() = "design.corners." + name.lowercase()
    val descriptionKey: String get() = "$labelKey.description"
}
