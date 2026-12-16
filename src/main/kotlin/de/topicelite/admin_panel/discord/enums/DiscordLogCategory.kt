package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.Translatable

/**
 * Gruppierung der Discord-Log-Ereignisse (Reihenfolge = Reihenfolge auf der Seite).
 * [label] ist der Text in den Log-Einträgen in Discord (`DiscordLogFormatter`, Systemsprache über
 * `BotTexts`); auf der Seite steht `discord-admin.log-category.<wert>`.
 */
enum class DiscordLogCategory : Translatable {
    MEMBER,
    MESSAGE,
    MODERATION,
    VOICE,
    CHANNEL,
    ROLE,
    SERVER,
    INVITE,
    COMMUNITY;

    override val labelKey: String get() = "discord-admin.log-category.${name.lowercase()}"

    /** Name der Gruppe in der Fußzeile eines Log-Eintrags, in der Systemsprache. */
    fun label(bot: BotTexts): String = when (this) {
        MEMBER -> bot.get("bot.logs.category.member")
        MESSAGE -> bot.get("bot.logs.category.message")
        MODERATION -> bot.get("bot.logs.category.moderation")
        VOICE -> bot.get("bot.logs.category.voice")
        CHANNEL -> bot.get("bot.logs.category.channel")
        ROLE -> bot.get("bot.logs.category.role")
        SERVER -> bot.get("bot.logs.category.server")
        INVITE -> bot.get("bot.logs.category.invite")
        COMMUNITY -> bot.get("bot.logs.category.community")
    }
}
