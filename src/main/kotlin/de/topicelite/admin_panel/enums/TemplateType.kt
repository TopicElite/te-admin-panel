package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/** Wo eine Sanktions-Vorlage angeboten wird. Name im Panel über [labelKey] (Bündel `i18n/sanction-templates`). */
enum class TemplateType : Translatable {
    EVERYWHERE,
    WARN,
    TEMPBAN,
    BAN,
    NOTES;

    override val labelKey: String get() = "sanction-templates.type.${name.lowercase()}"
}
