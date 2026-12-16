package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.services.DiscordLogFormatter
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.audit.AuditLogEntry
import net.dv8tion.jda.api.audit.AuditLogKey
import java.time.OffsetDateTime

/** Was ein Audit-Log-Eintrag in den Discord-Logs zeigt; nur die Zeilen sind immer gesetzt. */
internal data class AuditEntryDetails(
    val lines: List<String>,
    val targetUserId: Long? = null,
    val thumbnailUrl: String? = null,
    val panelPath: String? = null,
    val channelId: Long? = null,
)

/** Audit-Log-Eintrag → Log-Ereignis und Zeilen. Liest nur JDA-Caches, kein REST. */
internal object AuditLogEntryFormatter {

    private const val MAX_REASON_LENGTH = 500

    fun eventTypeFor(entry: AuditLogEntry): DiscordLogEventType? = when (entry.type) {
        ActionType.BAN -> DiscordLogEventType.MEMBER_BAN
        ActionType.UNBAN -> DiscordLogEventType.MEMBER_UNBAN
        ActionType.KICK -> DiscordLogEventType.MEMBER_KICK
        ActionType.PRUNE -> DiscordLogEventType.MEMBER_PRUNE
        // Nur Timeouts — Nickname kommt vom Gateway, Server-stumm/-taub ebenso (VOICE_MOD).
        ActionType.MEMBER_UPDATE -> when {
            entry.getChangeByKey(AuditLogKey.MEMBER_TIME_OUT) == null -> null
            timeoutUntil(entry) != null -> DiscordLogEventType.MEMBER_TIMEOUT
            else -> DiscordLogEventType.MEMBER_TIMEOUT_REMOVED
        }
        ActionType.MEMBER_ROLE_UPDATE -> DiscordLogEventType.MEMBER_ROLE_UPDATE
        ActionType.CHANNEL_CREATE -> DiscordLogEventType.CHANNEL_CREATE
        ActionType.CHANNEL_UPDATE -> DiscordLogEventType.CHANNEL_UPDATE
        ActionType.CHANNEL_DELETE -> DiscordLogEventType.CHANNEL_DELETE
        ActionType.CHANNEL_OVERRIDE_CREATE, ActionType.CHANNEL_OVERRIDE_UPDATE, ActionType.CHANNEL_OVERRIDE_DELETE ->
            DiscordLogEventType.CHANNEL_PERMISSIONS
        ActionType.THREAD_CREATE -> DiscordLogEventType.THREAD_CREATE
        ActionType.THREAD_UPDATE -> DiscordLogEventType.THREAD_UPDATE
        ActionType.THREAD_DELETE -> DiscordLogEventType.THREAD_DELETE
        ActionType.ROLE_CREATE -> DiscordLogEventType.ROLE_CREATE
        ActionType.ROLE_UPDATE -> DiscordLogEventType.ROLE_UPDATE
        ActionType.ROLE_DELETE -> DiscordLogEventType.ROLE_DELETE
        ActionType.GUILD_UPDATE -> DiscordLogEventType.GUILD_UPDATE
        ActionType.EMOJI_CREATE, ActionType.EMOJI_UPDATE, ActionType.EMOJI_DELETE -> DiscordLogEventType.EMOJI_UPDATE
        ActionType.STICKER_CREATE, ActionType.STICKER_UPDATE, ActionType.STICKER_DELETE -> DiscordLogEventType.STICKER_UPDATE
        ActionType.WEBHOOK_CREATE, ActionType.WEBHOOK_UPDATE, ActionType.WEBHOOK_REMOVE -> DiscordLogEventType.WEBHOOK_UPDATE
        ActionType.INTEGRATION_CREATE, ActionType.INTEGRATION_UPDATE, ActionType.INTEGRATION_DELETE, ActionType.BOT_ADD ->
            DiscordLogEventType.INTEGRATION_UPDATE
        ActionType.SCHEDULED_EVENT_CREATE, ActionType.SCHEDULED_EVENT_UPDATE, ActionType.SCHEDULED_EVENT_DELETE ->
            DiscordLogEventType.SCHEDULED_EVENT
        ActionType.AUTO_MODERATION_RULE_CREATE, ActionType.AUTO_MODERATION_RULE_UPDATE, ActionType.AUTO_MODERATION_RULE_DELETE ->
            DiscordLogEventType.AUTOMOD_RULE
        else -> null
    }

    fun changesOf(entry: AuditLogEntry): Map<String, Pair<Any?, Any?>> =
        entry.changes.mapValues { (_, change) -> change.getOldValue<Any?>() to change.getNewValue<Any?>() }

    /** Kanal nur umsortiert — diese Einträge sammelt der Listener zu einem. */
    fun isPositionOnly(entry: AuditLogEntry): Boolean =
        entry.type == ActionType.CHANNEL_UPDATE && entry.changes.isNotEmpty() && entry.changes.keys.all { it == "position" }

    fun describe(bot: BotTexts, entry: AuditLogEntry, type: DiscordLogEventType): AuditEntryDetails {
        val changes = changesOf(entry)
        val name = (changes["name"]?.second ?: changes["name"]?.first)?.toString()
        val details = when (entry.type) {
            ActionType.BAN, ActionType.UNBAN, ActionType.KICK, ActionType.MEMBER_UPDATE, ActionType.MEMBER_ROLE_UPDATE ->
                memberDetails(bot, entry, type, changes)
            ActionType.PRUNE -> AuditEntryDetails(pruneLines(bot, entry))
            ActionType.CHANNEL_CREATE, ActionType.CHANNEL_UPDATE, ActionType.CHANNEL_DELETE,
            ActionType.THREAD_CREATE, ActionType.THREAD_UPDATE, ActionType.THREAD_DELETE ->
                AuditEntryDetails(channelLines(bot, entry, name, changes), channelId = entry.targetIdLong)
            ActionType.CHANNEL_OVERRIDE_CREATE, ActionType.CHANNEL_OVERRIDE_UPDATE, ActionType.CHANNEL_OVERRIDE_DELETE ->
                AuditEntryDetails(overrideLines(bot, entry, changes), channelId = entry.targetIdLong)
            ActionType.ROLE_CREATE, ActionType.ROLE_UPDATE, ActionType.ROLE_DELETE ->
                AuditEntryDetails(roleLines(bot, entry, name, changes))
            ActionType.EMOJI_CREATE, ActionType.EMOJI_UPDATE, ActionType.EMOJI_DELETE -> emojiDetails(bot, entry, name, changes)
            ActionType.BOT_ADD ->
                AuditEntryDetails(listOf("**" + bot.get("bot.logs.field.bot") + ":** " + DiscordLogFormatter.userLine(entry.targetIdLong, entry.jda.getUserById(entry.targetIdLong)?.name)))
            else -> AuditEntryDetails(otherLines(bot, entry, name, changes))
        }
        return details.copy(lines = withReason(bot, entry, details.lines))
    }

    private fun withReason(bot: BotTexts, entry: AuditLogEntry, lines: List<String>): List<String> {
        val all = lines.toMutableList()
        entry.reason?.takeIf { it.isNotBlank() }?.let { all += "**" + bot.get("bot.logs.field.reason") + ":** " + DiscordLogFormatter.truncate(it, MAX_REASON_LENGTH) }
        if (all.isEmpty()) all += bot.get("bot.logs.value.no-audit-details")
        return all
    }

    private fun memberDetails(bot: BotTexts, entry: AuditLogEntry, type: DiscordLogEventType, changes: Map<String, Pair<Any?, Any?>>): AuditEntryDetails {
        val target = entry.targetIdLong
        val user = entry.jda.getUserById(target)
        val lines = mutableListOf(DiscordLogFormatter.userLine(target, user?.name))
        if (type == DiscordLogEventType.MEMBER_TIMEOUT) {
            timeoutUntil(entry)?.let { until ->
                val epoch = until.toEpochSecond()
                lines += "**" + bot.get("bot.logs.field.until") + ":** <t:$epoch:f> (<t:$epoch:R>)"
                lines += "**" + bot.get("bot.logs.field.duration") + ":** " + DiscordLogFormatter.duration(bot, OffsetDateTime.now(), until)
            }
        }
        if (entry.type == ActionType.MEMBER_ROLE_UPDATE) {
            lines += DiscordLogFormatter.auditChangeLines(bot, changes.filterKeys { it == "\$add" || it == "\$remove" })
        }
        return AuditEntryDetails(lines, targetUserId = target, thumbnailUrl = user?.effectiveAvatarUrl, panelPath = "/user/$target/view")
    }

    private fun pruneLines(bot: BotTexts, entry: AuditLogEntry): List<String> = buildList {
        option(entry, "members_removed")?.let { add(bot.get("bot.logs.prune.removed", it)) }
        option(entry, "delete_member_days")?.let { add(bot.get("bot.logs.prune.inactive", it)) }
    }

    private fun channelLines(bot: BotTexts, entry: AuditLogEntry, name: String?, changes: Map<String, Pair<Any?, Any?>>): List<String> {
        val target = entry.targetIdLong
        val thread = entry.type.name.startsWith("THREAD_")
        val label = bot.get(if (thread) "bot.logs.field.thread" else "bot.logs.field.channel")
        val deleted = entry.type == ActionType.CHANNEL_DELETE || entry.type == ActionType.THREAD_DELETE
        val head = if (deleted) {
            "**$label:** ${DiscordLogFormatter.code("#" + (name ?: "?"))} · ${DiscordLogFormatter.code(target.toString())}"
        } else {
            "**$label:** <#$target>" + codeSuffix(name)
        }
        return listOf(head) + DiscordLogFormatter.auditChangeLines(bot, AuditLogTitles.withChannelTypeNames(bot, changes))
    }

    private fun overrideLines(bot: BotTexts, entry: AuditLogEntry, changes: Map<String, Pair<Any?, Any?>>): List<String> {
        val lines = mutableListOf("**" + bot.get("bot.logs.field.channel") + ":** <#${entry.targetIdLong}>")
        val holderId = option(entry, "id") ?: (changes["id"]?.second ?: changes["id"]?.first)?.toString()
        val holderType = option(entry, "type") ?: (changes["type"]?.second ?: changes["type"]?.first)?.toString()
        if (holderId != null) {
            lines += when (holderType) {
                "1", "member" -> "**" + bot.get("bot.logs.field.for") + ":** <@$holderId>"
                else -> "**" + bot.get("bot.logs.field.for") + ":** <@&$holderId>" + codeSuffix(option(entry, "role_name"))
            }
        }
        lines += DiscordLogFormatter.auditChangeLines(bot, changes.filterKeys { it != "id" && it != "type" })
        return lines
    }

    private fun roleLines(bot: BotTexts, entry: AuditLogEntry, name: String?, changes: Map<String, Pair<Any?, Any?>>): List<String> {
        val target = entry.targetIdLong
        val head = if (entry.type == ActionType.ROLE_DELETE) {
            "**" + bot.get("bot.logs.field.role") + ":** ${DiscordLogFormatter.code(name ?: "?")} · ${DiscordLogFormatter.code(target.toString())}"
        } else {
            "**" + bot.get("bot.logs.field.role") + ":** <@&$target>" + codeSuffix(name)
        }
        return listOf(head) + DiscordLogFormatter.auditChangeLines(bot, changes)
    }

    private fun emojiDetails(bot: BotTexts, entry: AuditLogEntry, name: String?, changes: Map<String, Pair<Any?, Any?>>): AuditEntryDetails {
        val target = entry.targetIdLong
        val emojiName = name ?: "?"
        val changeLines = DiscordLogFormatter.auditChangeLines(bot, changes)
        if (entry.type == ActionType.EMOJI_DELETE) {
            val head = "**" + bot.get("bot.logs.field.emoji") + ":** ${DiscordLogFormatter.code(":$emojiName:")} · ${DiscordLogFormatter.code(target.toString())}"
            return AuditEntryDetails(listOf(head) + changeLines)
        }
        val head = "**" + bot.get("bot.logs.field.emoji") + ":** <:$emojiName:$target> ${DiscordLogFormatter.code(":$emojiName:")}"
        return AuditEntryDetails(listOf(head) + changeLines, thumbnailUrl = "https://cdn.discordapp.com/emojis/$target.png")
    }

    /** Server, Sticker, Webhooks, Integrationen, Events, AutoMod-Regeln: Name + Änderungen. */
    private fun otherLines(bot: BotTexts, entry: AuditLogEntry, name: String?, changes: Map<String, Pair<Any?, Any?>>): List<String> {
        val lines = mutableListOf<String>()
        if (entry.type != ActionType.GUILD_UPDATE) {
            lines += "**${AuditLogTitles.objectLabel(bot, entry.type)}:** " +
                (name?.let { DiscordLogFormatter.code(it) + " · " } ?: "") + DiscordLogFormatter.code(entry.targetIdLong.toString())
        }
        lines += DiscordLogFormatter.auditChangeLines(bot, changes)
        return lines
    }

    private fun codeSuffix(text: String?): String = text?.let { " · ${DiscordLogFormatter.code(it)}" } ?: ""

    /** Ende des Timeouts, wenn er in der Zukunft liegt — sonst `null` (= aufgehoben). */
    private fun timeoutUntil(entry: AuditLogEntry): OffsetDateTime? {
        val raw = entry.getChangeByKey(AuditLogKey.MEMBER_TIME_OUT)?.getNewValue<Any?>()?.toString() ?: return null
        val until = runCatching { OffsetDateTime.parse(raw) }.getOrNull() ?: return null
        return until.takeIf { it.isAfter(OffsetDateTime.now()) }
    }

    private fun option(entry: AuditLogEntry, key: String): String? =
        entry.options[key]?.toString()?.takeIf { it.isNotBlank() }
}
