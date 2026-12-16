package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.Permission

/** Bezeichnungen für den [DiscordLogFormatter]: Audit-Log-Schlüssel und Rechte, in der Systemsprache. */
internal object DiscordLogLabels {

    /** Audit-Log-Schlüssel mit eigener Bezeichnung ([keyLabel]); die Reihenfolge ist zugleich die Anzeige-Reihenfolge. */
    val KEY_ORDER: List<String> = listOf(
        "name",
        "nick",
        "type",
        "topic",
        "description",
        "parent_id",
        "channel_id",
        "position",
        "nsfw",
        "rate_limit_per_user",
        "default_thread_rate_limit_per_user",
        "bitrate",
        "user_limit",
        "rtc_region",
        "status",
        "color",
        "hoist",
        "mentionable",
        "permissions",
        "allow",
        "deny",
        "\$add",
        "\$remove",
        "communication_disabled_until",
        "mute",
        "deaf",
        "avatar_hash",
        "icon_hash",
        "banner_hash",
        "splash_hash",
        "discovery_splash_hash",
        "unicode_emoji",
        "owner_id",
        "afk_channel_id",
        "afk_timeout",
        "system_channel_id",
        "rules_channel_id",
        "public_updates_channel_id",
        "safety_alerts_channel_id",
        "widget_enabled",
        "widget_channel_id",
        "verification_level",
        "explicit_content_filter",
        "default_message_notifications",
        "mfa_level",
        "vanity_url_code",
        "premium_progress_bar_enabled",
        "preferred_locale",
        "archived",
        "locked",
        "invitable",
        "auto_archive_duration",
        "applied_tags",
        "available_tags",
        "flags",
        "tags",
        "format_type",
        "code",
        "max_uses",
        "max_age",
        "uses",
        "temporary",
        "inviter_id",
        "enabled",
        "event_type",
        "trigger_type",
        "trigger_metadata",
        "actions",
        "exempt_roles",
        "exempt_channels",
        "entity_type",
        "location",
        "scheduled_start_time",
        "scheduled_end_time",
        "privacy_level",
        "permission_overwrites",
    )

    /** Bezeichnung eines Audit-Log-Schlüssels; `null` für unbekannte Schlüssel (erscheinen roh). */
    fun keyLabel(bot: BotTexts, key: String): String? = when (key) {
        "name" -> bot.get("bot.logs.audit-key.name")
        "nick" -> bot.get("bot.logs.audit-key.nick")
        "type" -> bot.get("bot.logs.audit-key.type")
        "topic" -> bot.get("bot.logs.audit-key.topic")
        "description" -> bot.get("bot.logs.audit-key.description")
        "parent_id" -> bot.get("bot.logs.audit-key.parent-id")
        "channel_id" -> bot.get("bot.logs.audit-key.channel-id")
        "position" -> bot.get("bot.logs.audit-key.position")
        "nsfw" -> bot.get("bot.logs.audit-key.nsfw")
        "rate_limit_per_user" -> bot.get("bot.logs.audit-key.rate-limit-per-user")
        "default_thread_rate_limit_per_user" -> bot.get("bot.logs.audit-key.default-thread-rate-limit-per-user")
        "bitrate" -> bot.get("bot.logs.audit-key.bitrate")
        "user_limit" -> bot.get("bot.logs.audit-key.user-limit")
        "rtc_region" -> bot.get("bot.logs.audit-key.rtc-region")
        "status" -> bot.get("bot.logs.audit-key.status")
        "color" -> bot.get("bot.logs.audit-key.color")
        "hoist" -> bot.get("bot.logs.audit-key.hoist")
        "mentionable" -> bot.get("bot.logs.audit-key.mentionable")
        "permissions" -> bot.get("bot.logs.audit-key.permissions")
        "allow" -> bot.get("bot.logs.audit-key.allow")
        "deny" -> bot.get("bot.logs.audit-key.deny")
        "\$add" -> bot.get("bot.logs.audit-key.add")
        "\$remove" -> bot.get("bot.logs.audit-key.remove")
        "communication_disabled_until" -> bot.get("bot.logs.audit-key.communication-disabled-until")
        "mute" -> bot.get("bot.logs.audit-key.mute")
        "deaf" -> bot.get("bot.logs.audit-key.deaf")
        "avatar_hash" -> bot.get("bot.logs.audit-key.avatar-hash")
        "icon_hash" -> bot.get("bot.logs.audit-key.icon-hash")
        "banner_hash" -> bot.get("bot.logs.audit-key.banner-hash")
        "splash_hash" -> bot.get("bot.logs.audit-key.splash-hash")
        "discovery_splash_hash" -> bot.get("bot.logs.audit-key.discovery-splash-hash")
        "unicode_emoji" -> bot.get("bot.logs.audit-key.unicode-emoji")
        "owner_id" -> bot.get("bot.logs.audit-key.owner-id")
        "afk_channel_id" -> bot.get("bot.logs.audit-key.afk-channel-id")
        "afk_timeout" -> bot.get("bot.logs.audit-key.afk-timeout")
        "system_channel_id" -> bot.get("bot.logs.audit-key.system-channel-id")
        "rules_channel_id" -> bot.get("bot.logs.audit-key.rules-channel-id")
        "public_updates_channel_id" -> bot.get("bot.logs.audit-key.public-updates-channel-id")
        "safety_alerts_channel_id" -> bot.get("bot.logs.audit-key.safety-alerts-channel-id")
        "widget_enabled" -> bot.get("bot.logs.audit-key.widget-enabled")
        "widget_channel_id" -> bot.get("bot.logs.audit-key.widget-channel-id")
        "verification_level" -> bot.get("bot.logs.audit-key.verification-level")
        "explicit_content_filter" -> bot.get("bot.logs.audit-key.explicit-content-filter")
        "default_message_notifications" -> bot.get("bot.logs.audit-key.default-message-notifications")
        "mfa_level" -> bot.get("bot.logs.audit-key.mfa-level")
        "vanity_url_code" -> bot.get("bot.logs.audit-key.vanity-url-code")
        "premium_progress_bar_enabled" -> bot.get("bot.logs.audit-key.premium-progress-bar-enabled")
        "preferred_locale" -> bot.get("bot.logs.audit-key.preferred-locale")
        "archived" -> bot.get("bot.logs.audit-key.archived")
        "locked" -> bot.get("bot.logs.audit-key.locked")
        "invitable" -> bot.get("bot.logs.audit-key.invitable")
        "auto_archive_duration" -> bot.get("bot.logs.audit-key.auto-archive-duration")
        "applied_tags" -> bot.get("bot.logs.audit-key.applied-tags")
        "available_tags" -> bot.get("bot.logs.audit-key.available-tags")
        "flags" -> bot.get("bot.logs.audit-key.flags")
        "tags" -> bot.get("bot.logs.audit-key.tags")
        "format_type" -> bot.get("bot.logs.audit-key.format-type")
        "code" -> bot.get("bot.logs.audit-key.code")
        "max_uses" -> bot.get("bot.logs.audit-key.max-uses")
        "max_age" -> bot.get("bot.logs.audit-key.max-age")
        "uses" -> bot.get("bot.logs.audit-key.uses")
        "temporary" -> bot.get("bot.logs.audit-key.temporary")
        "inviter_id" -> bot.get("bot.logs.audit-key.inviter-id")
        "enabled" -> bot.get("bot.logs.audit-key.enabled")
        "event_type" -> bot.get("bot.logs.audit-key.event-type")
        "trigger_type" -> bot.get("bot.logs.audit-key.trigger-type")
        "trigger_metadata" -> bot.get("bot.logs.audit-key.trigger-metadata")
        "actions" -> bot.get("bot.logs.audit-key.actions")
        "exempt_roles" -> bot.get("bot.logs.audit-key.exempt-roles")
        "exempt_channels" -> bot.get("bot.logs.audit-key.exempt-channels")
        "entity_type" -> bot.get("bot.logs.audit-key.entity-type")
        "location" -> bot.get("bot.logs.audit-key.location")
        "scheduled_start_time" -> bot.get("bot.logs.audit-key.scheduled-start-time")
        "scheduled_end_time" -> bot.get("bot.logs.audit-key.scheduled-end-time")
        "privacy_level" -> bot.get("bot.logs.audit-key.privacy-level")
        "permission_overwrites" -> bot.get("bot.logs.audit-key.permission-overwrites")
        else -> null
    }

    val CHANNEL_KEYS = setOf(
        "parent_id", "channel_id", "afk_channel_id", "system_channel_id", "rules_channel_id",
        "public_updates_channel_id", "safety_alerts_channel_id", "widget_channel_id",
    )
    val USER_KEYS = setOf("owner_id", "inviter_id")
    val PERMISSION_KEYS = setOf("permissions", "allow", "deny")
    val ROLE_LIST_KEYS = setOf("\$add", "\$remove", "exempt_roles")

    /** Name eines Rechts; `null` = keiner hinterlegt, dann gilt `Permission.getName()` (englisch). */
    fun permissionName(bot: BotTexts, permission: Permission): String? = when (permission) {
        Permission.ADMINISTRATOR -> bot.get("bot.logs.permission.administrator")
        Permission.MANAGE_SERVER -> bot.get("bot.logs.permission.manage-server")
        Permission.MANAGE_CHANNEL -> bot.get("bot.logs.permission.manage-channel")
        // Gleiches Bit (28): auf Server-Ebene „Rollen", auf Kanal-Ebene „Berechtigungen" — ein Name, sonst doppelt.
        Permission.MANAGE_ROLES, Permission.MANAGE_PERMISSIONS -> bot.get("bot.logs.permission.manage-roles")
        Permission.MANAGE_WEBHOOKS -> bot.get("bot.logs.permission.manage-webhooks")
        Permission.MANAGE_GUILD_EXPRESSIONS -> bot.get("bot.logs.permission.manage-guild-expressions")
        Permission.CREATE_GUILD_EXPRESSIONS -> bot.get("bot.logs.permission.create-guild-expressions")
        Permission.MANAGE_EVENTS -> bot.get("bot.logs.permission.manage-events")
        Permission.CREATE_SCHEDULED_EVENTS -> bot.get("bot.logs.permission.create-scheduled-events")
        Permission.VIEW_AUDIT_LOGS -> bot.get("bot.logs.permission.view-audit-logs")
        Permission.VIEW_GUILD_INSIGHTS -> bot.get("bot.logs.permission.view-guild-insights")
        Permission.VIEW_CREATOR_MONETIZATION_ANALYTICS -> bot.get("bot.logs.permission.view-creator-monetization-analytics")
        Permission.VIEW_CHANNEL -> bot.get("bot.logs.permission.view-channel")
        Permission.CREATE_INSTANT_INVITE -> bot.get("bot.logs.permission.create-instant-invite")
        Permission.KICK_MEMBERS -> bot.get("bot.logs.permission.kick-members")
        Permission.BAN_MEMBERS -> bot.get("bot.logs.permission.ban-members")
        Permission.MODERATE_MEMBERS -> bot.get("bot.logs.permission.moderate-members")
        Permission.NICKNAME_CHANGE -> bot.get("bot.logs.permission.nickname-change")
        Permission.NICKNAME_MANAGE -> bot.get("bot.logs.permission.nickname-manage")
        Permission.MESSAGE_ADD_REACTION -> bot.get("bot.logs.permission.message-add-reaction")
        Permission.MESSAGE_SEND -> bot.get("bot.logs.permission.message-send")
        Permission.MESSAGE_TTS -> bot.get("bot.logs.permission.message-tts")
        Permission.MESSAGE_MANAGE -> bot.get("bot.logs.permission.message-manage")
        Permission.MESSAGE_EMBED_LINKS -> bot.get("bot.logs.permission.message-embed-links")
        Permission.MESSAGE_ATTACH_FILES -> bot.get("bot.logs.permission.message-attach-files")
        Permission.MESSAGE_HISTORY -> bot.get("bot.logs.permission.message-history")
        Permission.MESSAGE_MENTION_EVERYONE -> bot.get("bot.logs.permission.message-mention-everyone")
        Permission.MESSAGE_EXT_EMOJI -> bot.get("bot.logs.permission.message-ext-emoji")
        Permission.MESSAGE_EXT_STICKER -> bot.get("bot.logs.permission.message-ext-sticker")
        Permission.MESSAGE_ATTACH_VOICE_MESSAGE -> bot.get("bot.logs.permission.message-attach-voice-message")
        Permission.MESSAGE_SEND_POLLS -> bot.get("bot.logs.permission.message-send-polls")
        Permission.MESSAGE_SEND_IN_THREADS -> bot.get("bot.logs.permission.message-send-in-threads")
        Permission.USE_APPLICATION_COMMANDS -> bot.get("bot.logs.permission.use-application-commands")
        Permission.USE_EXTERNAL_APPLICATIONS -> bot.get("bot.logs.permission.use-external-applications")
        Permission.USE_EMBEDDED_ACTIVITIES -> bot.get("bot.logs.permission.use-embedded-activities")
        Permission.PIN_MESSAGES -> bot.get("bot.logs.permission.pin-messages")
        Permission.BYPASS_SLOWMODE -> bot.get("bot.logs.permission.bypass-slowmode")
        Permission.MANAGE_THREADS -> bot.get("bot.logs.permission.manage-threads")
        Permission.CREATE_PUBLIC_THREADS -> bot.get("bot.logs.permission.create-public-threads")
        Permission.CREATE_PRIVATE_THREADS -> bot.get("bot.logs.permission.create-private-threads")
        Permission.PRIORITY_SPEAKER -> bot.get("bot.logs.permission.priority-speaker")
        Permission.VOICE_STREAM -> bot.get("bot.logs.permission.voice-stream")
        Permission.VOICE_CONNECT -> bot.get("bot.logs.permission.voice-connect")
        Permission.VOICE_SPEAK -> bot.get("bot.logs.permission.voice-speak")
        Permission.VOICE_MUTE_OTHERS -> bot.get("bot.logs.permission.voice-mute-others")
        Permission.VOICE_DEAF_OTHERS -> bot.get("bot.logs.permission.voice-deaf-others")
        Permission.VOICE_MOVE_OTHERS -> bot.get("bot.logs.permission.voice-move-others")
        Permission.VOICE_USE_VAD -> bot.get("bot.logs.permission.voice-use-vad")
        Permission.VOICE_USE_SOUNDBOARD -> bot.get("bot.logs.permission.voice-use-soundboard")
        Permission.VOICE_USE_EXTERNAL_SOUNDS -> bot.get("bot.logs.permission.voice-use-external-sounds")
        Permission.VOICE_SET_STATUS -> bot.get("bot.logs.permission.voice-set-status")
        Permission.REQUEST_TO_SPEAK -> bot.get("bot.logs.permission.request-to-speak")
        else -> null
    }
}
