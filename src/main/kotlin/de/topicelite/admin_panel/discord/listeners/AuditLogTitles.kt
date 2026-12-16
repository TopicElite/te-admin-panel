package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.entities.channel.ChannelType

/** Überschriften und Bezeichnungen der Discord-Logs aus dem Audit-Log ([DiscordLogAuditListener]). */
internal object AuditLogTitles {

    fun title(bot: BotTexts, action: ActionType, type: DiscordLogEventType): String = when (action) {
        ActionType.BAN -> bot.get("bot.logs.title.ban")
        ActionType.UNBAN -> bot.get("bot.logs.title.unban")
        ActionType.KICK -> bot.get("bot.logs.title.kick")
        ActionType.PRUNE -> bot.get("bot.logs.title.prune")
        ActionType.MEMBER_UPDATE ->
            bot.get(if (type == DiscordLogEventType.MEMBER_TIMEOUT) "bot.logs.title.timeout" else "bot.logs.title.timeout-removed")
        ActionType.MEMBER_ROLE_UPDATE -> bot.get("bot.logs.title.member-role-update")
        ActionType.CHANNEL_CREATE -> bot.get("bot.logs.title.channel-create")
        ActionType.CHANNEL_UPDATE -> bot.get("bot.logs.title.channel-update")
        ActionType.CHANNEL_DELETE -> bot.get("bot.logs.title.channel-delete")
        ActionType.CHANNEL_OVERRIDE_CREATE -> bot.get("bot.logs.title.channel-override-create")
        ActionType.CHANNEL_OVERRIDE_UPDATE -> bot.get("bot.logs.title.channel-override-update")
        ActionType.CHANNEL_OVERRIDE_DELETE -> bot.get("bot.logs.title.channel-override-delete")
        ActionType.THREAD_CREATE -> bot.get("bot.logs.title.thread-create")
        ActionType.THREAD_UPDATE -> bot.get("bot.logs.title.thread-update")
        ActionType.THREAD_DELETE -> bot.get("bot.logs.title.thread-delete")
        ActionType.ROLE_CREATE -> bot.get("bot.logs.title.role-create")
        ActionType.ROLE_UPDATE -> bot.get("bot.logs.title.role-update")
        ActionType.ROLE_DELETE -> bot.get("bot.logs.title.role-delete")
        ActionType.GUILD_UPDATE -> bot.get("bot.logs.title.guild-update")
        ActionType.EMOJI_CREATE -> bot.get("bot.logs.title.emoji-create")
        ActionType.EMOJI_UPDATE -> bot.get("bot.logs.title.emoji-update")
        ActionType.EMOJI_DELETE -> bot.get("bot.logs.title.emoji-delete")
        ActionType.STICKER_CREATE -> bot.get("bot.logs.title.sticker-create")
        ActionType.STICKER_UPDATE -> bot.get("bot.logs.title.sticker-update")
        ActionType.STICKER_DELETE -> bot.get("bot.logs.title.sticker-delete")
        ActionType.WEBHOOK_CREATE -> bot.get("bot.logs.title.webhook-create")
        ActionType.WEBHOOK_UPDATE -> bot.get("bot.logs.title.webhook-update")
        ActionType.WEBHOOK_REMOVE -> bot.get("bot.logs.title.webhook-remove")
        ActionType.INTEGRATION_CREATE -> bot.get("bot.logs.title.integration-create")
        ActionType.INTEGRATION_UPDATE -> bot.get("bot.logs.title.integration-update")
        ActionType.INTEGRATION_DELETE -> bot.get("bot.logs.title.integration-delete")
        ActionType.BOT_ADD -> bot.get("bot.logs.title.bot-add")
        ActionType.SCHEDULED_EVENT_CREATE -> bot.get("bot.logs.title.scheduled-event-create")
        ActionType.SCHEDULED_EVENT_UPDATE -> bot.get("bot.logs.title.scheduled-event-update")
        ActionType.SCHEDULED_EVENT_DELETE -> bot.get("bot.logs.title.scheduled-event-delete")
        ActionType.AUTO_MODERATION_RULE_CREATE -> bot.get("bot.logs.title.auto-moderation-rule-create")
        ActionType.AUTO_MODERATION_RULE_UPDATE -> bot.get("bot.logs.title.auto-moderation-rule-update")
        ActionType.AUTO_MODERATION_RULE_DELETE -> bot.get("bot.logs.title.auto-moderation-rule-delete")
        else -> type.title(bot)
    }

    /** Bezeichnung des betroffenen Objekts für Einträge ohne eigene Darstellung. */
    fun objectLabel(bot: BotTexts, type: ActionType): String = when (type) {
        ActionType.STICKER_CREATE, ActionType.STICKER_UPDATE, ActionType.STICKER_DELETE -> bot.get("bot.logs.object.sticker")
        ActionType.WEBHOOK_CREATE, ActionType.WEBHOOK_UPDATE, ActionType.WEBHOOK_REMOVE -> bot.get("bot.logs.object.webhook")
        ActionType.INTEGRATION_CREATE, ActionType.INTEGRATION_UPDATE, ActionType.INTEGRATION_DELETE -> bot.get("bot.logs.object.integration")
        ActionType.SCHEDULED_EVENT_CREATE, ActionType.SCHEDULED_EVENT_UPDATE, ActionType.SCHEDULED_EVENT_DELETE -> bot.get("bot.logs.object.event")
        ActionType.AUTO_MODERATION_RULE_CREATE, ActionType.AUTO_MODERATION_RULE_UPDATE,
        ActionType.AUTO_MODERATION_RULE_DELETE -> bot.get("bot.logs.object.automod-rule")
        else -> bot.get("bot.logs.object.other")
    }

    fun channelTypeName(bot: BotTexts, type: ChannelType): String = when (type) {
        ChannelType.TEXT -> bot.get("bot.logs.channel-type.text")
        ChannelType.VOICE -> bot.get("bot.logs.channel-type.voice")
        ChannelType.CATEGORY -> bot.get("bot.logs.channel-type.category")
        ChannelType.NEWS -> bot.get("bot.logs.channel-type.news")
        ChannelType.STAGE -> bot.get("bot.logs.channel-type.stage")
        ChannelType.FORUM -> bot.get("bot.logs.channel-type.forum")
        ChannelType.MEDIA -> bot.get("bot.logs.channel-type.media")
        ChannelType.GUILD_PUBLIC_THREAD -> bot.get("bot.logs.channel-type.guild-public-thread")
        ChannelType.GUILD_PRIVATE_THREAD -> bot.get("bot.logs.channel-type.guild-private-thread")
        ChannelType.GUILD_NEWS_THREAD -> bot.get("bot.logs.channel-type.guild-news-thread")
        else -> type.name
    }

    /** Ersetzt den Zahlenwert `type` durch einen lesbaren Kanaltyp. */
    fun withChannelTypeNames(bot: BotTexts, changes: Map<String, Pair<Any?, Any?>>): Map<String, Pair<Any?, Any?>> {
        val typeChange = changes["type"] ?: return changes
        fun name(value: Any?): Any? = (value as? Number)?.let { channelTypeName(bot, ChannelType.fromId(it.toInt())) } ?: value
        return changes + ("type" to (name(typeChange.first) to name(typeChange.second)))
    }
}
