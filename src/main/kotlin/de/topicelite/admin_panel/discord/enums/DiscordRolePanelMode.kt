package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Verhalten eines Rollenvergabe-Panels beim Klick.
 *
 * Die ersten vier Modi zeigen je Rolle einen Button. Die Dialog-Modi ([dialog] = `true`) zeigen
 * stattdessen **einen** Button, der ein Discord-Fenster (Modal) mit allen Rollen des Panels
 * öffnet — Haken bzw. Optionsfelder, eigene Rollen vorab gewählt. Ihre einzelnen Rollen-Buttons
 * (Ausweichweg „Als Buttons anzeigen“) verhalten sich wie `TOGGLE` (`DIALOG`) bzw. `UNIQUE`
 * (`DIALOG_UNIQUE`).
 *
 * Name und Erklärung auf der Seite: `discord-admin.panel-mode.<wert>` und `….description`.
 */
enum class DiscordRolePanelMode(val dialog: Boolean = false) : Translatable {
    TOGGLE,
    UNIQUE,
    ADD_ONLY,
    REMOVE_ONLY,
    DIALOG(dialog = true),
    DIALOG_UNIQUE(dialog = true);

    override val labelKey: String get() = "discord-admin.panel-mode.${name.lowercase().replace('_', '-')}"
    val descriptionKey: String get() = "$labelKey.description"
}
