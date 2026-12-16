package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Anzeigedichte des Panels, je WebUser waehlbar.
 *
 * Der Enum-Name landet kleingeschrieben als `data-density` am `<html>`-Element und schaltet dort
 * die Zeilenhoehen- und Padding-Tokens um. [COMFORTABLE] ist der Default und entspricht exakt dem
 * heutigen Aussehen — wer nichts einstellt, sieht das Panel unveraendert.
 *
 * Gedacht ist die Einstellung fuer lange Tabellen: [COMPACT] bringt mehr Zeilen auf den Schirm,
 * ohne die Schriftgroesse anzutasten — Lesbarkeit soll nicht der Preis sein. Abstaende, die eine
 * Bedeutung tragen (Trennlinien, Abgrenzung von Karten), haengen deshalb bewusst nicht daran.
 * Texte: `design.density.<name>` und `….description`.
 */
enum class DesignDensity : Translatable {
    COMFORTABLE,
    COMPACT,
    ;

    override val labelKey: String get() = "design.density." + name.lowercase()
    val descriptionKey: String get() = "$labelKey.description"
}
