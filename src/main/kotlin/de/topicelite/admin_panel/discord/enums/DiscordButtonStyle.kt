package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable
import net.dv8tion.jda.api.components.buttons.ButtonStyle

/**
 * Color of a button in verification and role panels. Link and premium buttons are deliberately missing: the panels
 * only use custom-id buttons (`te_cm_*`). Name on the page: `discord-admin.button-style.<value>`.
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
