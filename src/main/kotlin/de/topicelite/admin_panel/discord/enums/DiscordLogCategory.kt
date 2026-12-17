package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.Translatable

/**
 * Group of Discord log events (order = order on the page). [label] is the text in the log entries in Discord
 * (`DiscordLogFormatter`, system language via `BotTexts`); the page shows `discord-admin.log-category.<value>`.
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

    /** Name of the group in the footer of a log entry, in the system language. */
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
