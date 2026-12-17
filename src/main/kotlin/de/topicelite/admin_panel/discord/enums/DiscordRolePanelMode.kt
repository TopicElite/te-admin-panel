package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Behaviour of a role panel on click.
 *
 * The first four modes show one button per role. The dialog modes ([dialog] = `true`) instead show **one** button
 * that opens a Discord modal with all roles of the panel: checkboxes or radio buttons, the member's roles
 * preselected. Their single role buttons (fallback "Show as buttons") behave like `TOGGLE` (`DIALOG`) or `UNIQUE`
 * (`DIALOG_UNIQUE`).
 *
 * Name and explanation on the page: `discord-admin.panel-mode.<value>` and `….description`.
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
