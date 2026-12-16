package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable
import net.dv8tion.jda.api.components.buttons.ButtonStyle

/**
 * Farbe eines Buttons in Verifizierungs- und Rollenvergabe-Panels. Link- und Premium-Buttons
 * gibt es hier bewusst nicht — die Panels arbeiten nur mit Custom-ID-Buttons (`te_cm_*`).
 * Name auf der Seite: `discord-admin.button-style.<wert>`.
 */
enum class DiscordButtonStyle : Translatable {
    PRIMARY,
    SECONDARY,
    SUCCESS,
    DANGER;

    override val labelKey: String get() = "discord-admin.button-style.${name.lowercase()}"

    fun toJda(): ButtonStyle = when (this) {
        PRIMARY -> ButtonStyle.PRIMARY
        SECONDARY -> ButtonStyle.SECONDARY
        SUCCESS -> ButtonStyle.SUCCESS
        DANGER -> ButtonStyle.DANGER
    }
}
