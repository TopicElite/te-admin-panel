package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Farbschema des Panels, je WebUser waehlbar.
 *
 * Der Enum-Name landet kleingeschrieben als `data-theme` am `<html>`-Element; das CSS haengt
 * die passenden Design-Tokens daran (`:root[data-theme="light"]` usw.).
 *
 * [PURE_BLACK] ist der Default und entspricht exakt dem bisherigen Aussehen — wer nichts
 * einstellt, sieht das Panel unveraendert. Texte: `design.theme.<name>` und `….description`.
 */
enum class DesignTheme : Translatable {
    LIGHT,
    DARK,
    PURE_BLACK,
    ;

    override val labelKey: String get() = "design.theme." + name.lowercase().replace('_', '-')
    val descriptionKey: String get() = "$labelKey.description"
}
