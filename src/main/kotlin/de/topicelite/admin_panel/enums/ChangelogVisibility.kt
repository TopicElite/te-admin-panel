package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

enum class ChangelogVisibility : Translatable {
    PUBLIC,
    INTERNAL,
    ;

    override val labelKey: String get() = "deploy.visibility." + name.lowercase()

    companion object {
        /** Maps the forms' "internal only" switch (`changelogInternal`) to a visibility. */
        fun of(internal: Boolean): ChangelogVisibility = if (internal) INTERNAL else PUBLIC
    }
}
