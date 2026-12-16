package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

enum class ChangelogVisibility : Translatable {
    PUBLIC,
    INTERNAL,
    ;

    override val labelKey: String get() = "deploy.visibility." + name.lowercase()

    companion object {
        /** Schalter „Nur intern“ der Formulare (`changelogInternal`) → Sichtbarkeit. */
        fun of(internal: Boolean): ChangelogVisibility = if (internal) INTERNAL else PUBLIC
    }
}
