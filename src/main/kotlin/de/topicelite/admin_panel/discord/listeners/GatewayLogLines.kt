package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.entities.DiscordCachedMessage
import de.topicelite.admin_panel.discord.services.DiscordLogFormatter
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.time.SystemTime
import net.dv8tion.jda.api.entities.Invite
import net.dv8tion.jda.api.entities.automod.AutoModResponse
import net.dv8tion.jda.api.utils.MarkdownSanitizer

/** Zeilen der Discord-Logs aus Gateway-Events ([DiscordLogListener]). */
internal object GatewayLogLines {

    /** Massenlöschung: so viele Nachrichten werden mit Text gezeigt, der Rest nur gezählt. */
    const val BULK_SHOWN_MAX = 15
    private const val BULK_LINE_MAX = 150

    fun deletedMessageLines(bot: BotTexts, cached: DiscordCachedMessage, channelId: Long): List<String> = buildList {
        add("**" + bot.get("bot.logs.field.author") + ":** " + DiscordLogFormatter.userLine(cached.authorId, cached.authorName))
        add("**" + bot.get("bot.logs.field.channel") + ":** <#$channelId>")
        val created = SystemTime.toInstant(cached.createdAt).epochSecond
        add("**" + bot.get("bot.logs.field.sent") + ":** <t:$created:f>" + if (cached.editedAt != null) " · " + bot.get("bot.logs.value.edited") else "")
        add("**" + bot.get("bot.logs.field.content") + ":** \n" + DiscordLogFormatter.quote(bot, cached.content))
        val files = cached.attachmentNames()
        if (files.isNotEmpty()) add("**" + bot.get("bot.logs.field.attachments") + ":** " + files.joinToString(", ") { DiscordLogFormatter.code(it) })
    }

    fun deleterLine(bot: BotTexts, deleterId: Long?, authorId: Long): String = "**" + bot.get("bot.logs.field.deleted-by") + ":** " + when (deleterId) {
        null -> bot.get("bot.logs.value.author-or-unknown")
        authorId -> bot.get("bot.logs.value.author-self")
        else -> "<@$deleterId>"
    }

    /** [cached] = die Nachrichten, die der Zwischenspeicher kennt; [total] = alle gelöschten. */
    fun bulkDeleteLines(bot: BotTexts, channelId: Long, total: Int, cached: List<DiscordCachedMessage>): List<String> {
        val shown = cached.sortedBy { it.createdAt }.take(BULK_SHOWN_MAX)
        return buildList {
            add("**" + bot.get("bot.logs.field.channel") + ":** <#$channelId>")
            add(bot.get("bot.logs.bulk.count", total, cached.size))
            shown.forEach {
                val text = DiscordLogFormatter.codeBlockSafe(it.content.replace('\n', ' '))
                add("**${MarkdownSanitizer.escape(it.authorName)}:** ${DiscordLogFormatter.truncate(text, BULK_LINE_MAX)}")
            }
            if (total > shown.size) add(bot.get("bot.logs.bulk.more", total - shown.size))
        }
    }

    fun beforeAfter(bot: BotTexts, old: String?, new: String?, missing: String): List<String> = listOf(
        "**" + bot.get("bot.logs.field.before") + ":** " + (old?.let { MarkdownSanitizer.escape(it) } ?: missing),
        "**" + bot.get("bot.logs.field.after") + ":** " + (new?.let { MarkdownSanitizer.escape(it) } ?: missing),
    )

    /** Laufzeit und Nutzungen kennt nur eine „expandierte" Einladung (Gateway-Create ist es normalerweise). */
    fun inviteLines(bot: BotTexts, invite: Invite, channelId: Long): List<String> {
        val expanded = invite.isExpanded
        val inviter = invite.inviter
        return listOfNotNull(
            "**" + bot.get("bot.logs.field.code") + ":** ${DiscordLogFormatter.code(invite.code)}",
            "**" + bot.get("bot.logs.field.channel") + ":** <#$channelId>",
            inviter?.let { "**" + bot.get("bot.logs.field.from") + ":** " + DiscordLogFormatter.userLine(it.idLong, it.name) },
            if (expanded) "**" + bot.get("bot.logs.field.max-uses") + ":** " + (if (invite.maxUses == 0) bot.get("bot.logs.value.unlimited") else invite.maxUses.toString()) else null,
            "**" + bot.get("bot.logs.field.expires") + ":** ${inviteExpiry(bot, invite)}",
            if (expanded && invite.isTemporary) "**" + bot.get("bot.logs.field.temporary-membership") + ":** " + bot.get("bot.logs.value.yes") else null,
        )
    }

    private fun inviteExpiry(bot: BotTexts, invite: Invite): String = when {
        !invite.isExpanded -> bot.get("bot.logs.value.unknown")
        invite.maxAge == 0 -> bot.get("bot.logs.value.never")
        else -> {
            val until = invite.timeCreated.plusSeconds(invite.maxAge.toLong()).toEpochSecond()
            "<t:$until:f> (<t:$until:R>)"
        }
    }

    fun autoModAction(bot: BotTexts, response: AutoModResponse): String = when (response.type) {
        AutoModResponse.Type.BLOCK_MESSAGE -> bot.get("bot.logs.automod.block-message")
        AutoModResponse.Type.SEND_ALERT_MESSAGE -> bot.get("bot.logs.automod.alert")
        AutoModResponse.Type.TIMEOUT ->
            response.timeoutDuration?.let { bot.get("bot.logs.automod.timeout-for", it.toMinutes()) } ?: bot.get("bot.logs.automod.timeout")
        AutoModResponse.Type.BLOCK_MEMBER_INTERACTION -> bot.get("bot.logs.automod.block-interaction")
        else -> response.type.name
    }
}
