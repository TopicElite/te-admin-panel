package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

enum class ChangelogEntryStatus : Translatable {
    PENDING,
    READY,
    PUBLISHED,
    DROPPED,
    ;

    override val labelKey: String get() = "deploy.entry-status." + name.lowercase()
}
