package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/** Where a sanction template is offered. */
enum class TemplateType : Translatable {
    EVERYWHERE,
    WARN,
    TEMPBAN,
    BAN,
    NOTES;

    override val labelKey: String get() = "sanction-templates.type.${name.lowercase()}"
}
