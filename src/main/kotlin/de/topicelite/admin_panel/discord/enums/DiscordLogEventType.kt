package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.CHANNEL
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.COMMUNITY
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.INVITE
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.MEMBER
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.MESSAGE
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.MODERATION
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.ROLE
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.SERVER
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory.VOICE
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.Translatable

// Accent colors of the log entries (container bar in Discord)
private const val GREEN = 0x2ECC71   // Join, unban, create
private const val ORANGE = 0xE67E22  // Leave
private const val RED = 0xE74C3C     // Delete, ban, kick
private const val BLUE = 0x3498DB    // Edit, change
private const val PURPLE = 0x9B59B6  // Voice channels
private const val TEAL = 0x1ABC9C    // Verification & role panels
private const val AMBER = 0xF39C12   // Errors, timeouts
private const val GREY = 0x95A5A6    // Other

/**
 * All events the Discord logs know. Each event has its own switch, channel and "log bot actions" checkbox in
 * `discord_log_event_setting`; without a row [defaultEnabled] and [defaultIncludeOwnBot] apply.
 *
 * Only `name` is stored, as a string (no enum type in the DB): renaming or removing a constant silently orphans old
 * rows instead of breaking inserts. The order here is the order on the page `/admin/discord/logs`.
 *
 * [title] is the title in Discord (log entries, system language via `BotTexts`); the page shows name and
 * explanation as `discord-admin.log-event.<value>` and `….description`.
 */
enum class DiscordLogEventType(
    val category: DiscordLogCategory,
    val color: Int,
    val defaultEnabled: Boolean,
    val defaultIncludeOwnBot: Boolean,
) : Translatable {

    MEMBER_JOIN(MEMBER, GREEN, true, true),
    MEMBER_LEAVE(MEMBER, ORANGE, true, true),
    MEMBER_ROLE_UPDATE(MEMBER, BLUE, true, false),
    MEMBER_NICKNAME(MEMBER, BLUE, true, true),
    MEMBER_NAME(MEMBER, BLUE, true, true),
    MEMBER_AVATAR(MEMBER, BLUE, false, true),
    MEMBER_BOOST(MEMBER, GREY, true, true),
    MEMBER_SCREENING(MEMBER, GREY, false, true),

    MESSAGE_EDIT(MESSAGE, BLUE, true, true),
    MESSAGE_DELETE(MESSAGE, RED, true, true),
    MESSAGE_BULK_DELETE(MESSAGE, RED, true, true),

    MEMBER_BAN(MODERATION, RED, true, true),
    MEMBER_UNBAN(MODERATION, GREEN, true, true),
    MEMBER_KICK(MODERATION, RED, true, true),
    MEMBER_TIMEOUT(MODERATION, AMBER, true, true),
    MEMBER_TIMEOUT_REMOVED(MODERATION, GREEN, true, true),
    MEMBER_PRUNE(MODERATION, RED, true, true),
    AUTOMOD_ACTION(MODERATION, AMBER, true, true),

    VOICE_JOIN(VOICE, PURPLE, true, true),
    VOICE_LEAVE(VOICE, PURPLE, true, true),
    VOICE_MOVE(VOICE, PURPLE, true, true),
    VOICE_MOD(VOICE, PURPLE, false, true),

    CHANNEL_CREATE(CHANNEL, GREEN, true, true),
    CHANNEL_UPDATE(CHANNEL, BLUE, true, true),
    CHANNEL_DELETE(CHANNEL, RED, true, true),
    CHANNEL_PERMISSIONS(CHANNEL, BLUE, true, true),
    THREAD_CREATE(CHANNEL, GREEN, false, true),
    THREAD_UPDATE(CHANNEL, BLUE, false, true),
    THREAD_DELETE(CHANNEL, RED, true, true),

    ROLE_CREATE(ROLE, GREEN, true, true),
    ROLE_UPDATE(ROLE, BLUE, true, true),
    ROLE_DELETE(ROLE, RED, true, true),

    GUILD_UPDATE(SERVER, BLUE, true, true),
    EMOJI_UPDATE(SERVER, BLUE, true, true),
    STICKER_UPDATE(SERVER, BLUE, true, true),
    WEBHOOK_UPDATE(SERVER, BLUE, true, true),
    INTEGRATION_UPDATE(SERVER, BLUE, true, true),
    SCHEDULED_EVENT(SERVER, GREY, false, true),
    AUTOMOD_RULE(SERVER, BLUE, true, true),

    INVITE_CREATE(INVITE, GREEN, true, true),
    INVITE_DELETE(INVITE, RED, false, true),

    VERIFICATION(COMMUNITY, TEAL, true, true),
    SELF_ROLE(COMMUNITY, TEAL, false, true),
    COMMUNITY_ERROR(COMMUNITY, AMBER, true, true),
    ;

    override val labelKey: String get() = "discord-admin.log-event.${name.lowercase().replace('_', '-')}"
    val descriptionKey: String get() = "$labelKey.description"

    /** Title of the log entry in Discord, in the system language. */
    fun title(bot: BotTexts): String = when (this) {
        MEMBER_JOIN -> bot.get("bot.logs.event.member-join")
        MEMBER_LEAVE -> bot.get("bot.logs.event.member-leave")
        MEMBER_ROLE_UPDATE -> bot.get("bot.logs.event.member-role-update")
        MEMBER_NICKNAME -> bot.get("bot.logs.event.member-nickname")
        MEMBER_NAME -> bot.get("bot.logs.event.member-name")
        MEMBER_AVATAR -> bot.get("bot.logs.event.member-avatar")
        MEMBER_BOOST -> bot.get("bot.logs.event.member-boost")
        MEMBER_SCREENING -> bot.get("bot.logs.event.member-screening")
        MESSAGE_EDIT -> bot.get("bot.logs.event.message-edit")
        MESSAGE_DELETE -> bot.get("bot.logs.event.message-delete")
        MESSAGE_BULK_DELETE -> bot.get("bot.logs.event.message-bulk-delete")
        MEMBER_BAN -> bot.get("bot.logs.event.member-ban")
        MEMBER_UNBAN -> bot.get("bot.logs.event.member-unban")
        MEMBER_KICK -> bot.get("bot.logs.event.member-kick")
        MEMBER_TIMEOUT -> bot.get("bot.logs.event.member-timeout")
        MEMBER_TIMEOUT_REMOVED -> bot.get("bot.logs.event.member-timeout-removed")
        MEMBER_PRUNE -> bot.get("bot.logs.event.member-prune")
        AUTOMOD_ACTION -> bot.get("bot.logs.event.automod-action")
        VOICE_JOIN -> bot.get("bot.logs.event.voice-join")
        VOICE_LEAVE -> bot.get("bot.logs.event.voice-leave")
        VOICE_MOVE -> bot.get("bot.logs.event.voice-move")
        VOICE_MOD -> bot.get("bot.logs.event.voice-mod")
        CHANNEL_CREATE -> bot.get("bot.logs.event.channel-create")
        CHANNEL_UPDATE -> bot.get("bot.logs.event.channel-update")
        CHANNEL_DELETE -> bot.get("bot.logs.event.channel-delete")
        CHANNEL_PERMISSIONS -> bot.get("bot.logs.event.channel-permissions")
        THREAD_CREATE -> bot.get("bot.logs.event.thread-create")
        THREAD_UPDATE -> bot.get("bot.logs.event.thread-update")
        THREAD_DELETE -> bot.get("bot.logs.event.thread-delete")
        ROLE_CREATE -> bot.get("bot.logs.event.role-create")
        ROLE_UPDATE -> bot.get("bot.logs.event.role-update")
        ROLE_DELETE -> bot.get("bot.logs.event.role-delete")
        GUILD_UPDATE -> bot.get("bot.logs.event.guild-update")
        EMOJI_UPDATE -> bot.get("bot.logs.event.emoji-update")
        STICKER_UPDATE -> bot.get("bot.logs.event.sticker-update")
        WEBHOOK_UPDATE -> bot.get("bot.logs.event.webhook-update")
        INTEGRATION_UPDATE -> bot.get("bot.logs.event.integration-update")
        SCHEDULED_EVENT -> bot.get("bot.logs.event.scheduled-event")
        AUTOMOD_RULE -> bot.get("bot.logs.event.automod-rule")
        INVITE_CREATE -> bot.get("bot.logs.event.invite-create")
        INVITE_DELETE -> bot.get("bot.logs.event.invite-delete")
        VERIFICATION -> bot.get("bot.logs.event.verification")
        SELF_ROLE -> bot.get("bot.logs.event.self-role")
        COMMUNITY_ERROR -> bot.get("bot.logs.event.community-error")
    }

    companion object {
        /** Stored key back to the type; unknown (removed) keys yield `null`. */
        fun fromKey(key: String): DiscordLogEventType? = entries.firstOrNull { it.name == key }
    }
}
