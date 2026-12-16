package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.UiMessage
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.exceptions.HierarchyException
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException
import net.dv8tion.jda.api.requests.ErrorResponse

/** Kurztext zu einem JDA-Fehler in der Systemsprache — für COMMUNITY_ERROR-Einträge in den Discord-Logs. */
internal fun discordErrorText(bot: BotTexts, t: Throwable): String = when (t) {
    is ErrorResponseException -> when (t.errorResponse) {
        ErrorResponse.MISSING_PERMISSIONS, ErrorResponse.MISSING_ACCESS -> bot.get("bot.community.error.missing-permissions")
        ErrorResponse.INVALID_FORM_BODY -> bot.get("bot.community.error.invalid-body")
        ErrorResponse.UNKNOWN_CHANNEL -> bot.get("bot.community.error.unknown-channel")
        ErrorResponse.UNKNOWN_MESSAGE -> bot.get("bot.community.error.unknown-message")
        ErrorResponse.UNKNOWN_ROLE -> bot.get("bot.community.error.unknown-role")
        ErrorResponse.UNKNOWN_MEMBER -> bot.get("bot.community.error.unknown-member")
        else -> bot.get("bot.community.error.other", t.meaning)
    }
    is HierarchyException -> bot.get("bot.community.error.hierarchy")
    is InsufficientPermissionException -> bot.get("bot.community.error.permission", t.permission.getName())
    else -> t.message ?: t.javaClass.simpleName
}

/** [discordErrorText] als Text fürs Panel — Seiten-Meldungen in der Sprache der Anfrage. */
internal fun discordErrorMessage(t: Throwable): UiMessage = when (t) {
    is ErrorResponseException -> when (t.errorResponse) {
        ErrorResponse.MISSING_PERMISSIONS, ErrorResponse.MISSING_ACCESS -> UiMessage("discord-admin.discord-error.missing-permissions")
        ErrorResponse.INVALID_FORM_BODY -> UiMessage("discord-admin.discord-error.invalid-body")
        ErrorResponse.UNKNOWN_CHANNEL -> UiMessage("discord-admin.discord-error.unknown-channel")
        ErrorResponse.UNKNOWN_MESSAGE -> UiMessage("discord-admin.discord-error.unknown-message")
        ErrorResponse.UNKNOWN_ROLE -> UiMessage("discord-admin.discord-error.unknown-role")
        ErrorResponse.UNKNOWN_MEMBER -> UiMessage("discord-admin.discord-error.unknown-member")
        else -> UiMessage("discord-admin.discord-error.other", t.meaning)
    }
    is HierarchyException -> UiMessage("discord-admin.discord-error.hierarchy")
    is InsufficientPermissionException -> UiMessage("discord-admin.discord-error.permission", t.permission.getName())
    else -> UiMessage("discord-admin.discord-error.other", t.message ?: t.javaClass.simpleName)
}
