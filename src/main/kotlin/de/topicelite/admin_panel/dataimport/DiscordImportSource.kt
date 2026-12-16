package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.audit.AuditLogEntry
import net.dv8tion.jda.api.audit.AuditLogKey
import net.dv8tion.jda.api.entities.Guild
import org.springframework.stereotype.Component

/**
 * Reads the bans and running timeouts of the guild as [ImportRecord]s. Who banned, and why, comes from
 * the audit log, which Discord keeps for 45 days only: older bans come with the ban reason but without
 * author and time, and say so in [ImportRecord.remark]. Blocking JDA calls — HTTP threads only.
 */
@Component
class DiscordImportSource(private val gateway: DiscordGateway) {

    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    fun read(): List<ImportRecord> {
        val guild = gateway.requireGuild()
        return bans(guild) + timeouts(guild)
    }

    fun guildName(): String = gateway.requireGuild().name

    private fun bans(guild: Guild): List<ImportRecord> {
        // forEachAsync reads every page; takeRemainingAsync(Int.MAX_VALUE) would allocate an array of that size.
        val bans = mutableListOf<Guild.Ban>()
        guild.retrieveBanList().forEachAsync { bans.add(it); true }.get()
        val actors = auditEntries(guild, ActionType.BAN)
        return bans.map { ban ->
            val entry = actors[ban.user.idLong]
            ImportRecord(
                kind = ImportKind.DISCORD_BAN,
                externalId = "ban:${ban.user.idLong}",
                identifiers = listOf("discord:${ban.user.idLong}"),
                playerName = ban.user.name,
                reason = entry?.reason ?: ban.reason,
                authorDiscordId = entry?.userIdLong,
                createdAt = SystemTime.utcOf(entry?.timeCreated),
                remark = if (entry == null) UNKNOWN_AUTHOR else null,
            )
        }
    }

    private fun timeouts(guild: Guild): List<ImportRecord> {
        val members = guild.loadMembers().get().filter { it.isTimedOut }
        val actors = auditEntries(guild, ActionType.MEMBER_UPDATE) { it.getChangeByKey(AuditLogKey.MEMBER_TIME_OUT) != null }
        return members.map { member ->
            val entry = actors[member.idLong]
            ImportRecord(
                kind = ImportKind.DISCORD_TIMEOUT,
                externalId = "timeout:${member.idLong}",
                identifiers = listOf("discord:${member.idLong}"),
                playerName = member.user.name,
                reason = entry?.reason,
                authorDiscordId = entry?.userIdLong,
                createdAt = SystemTime.utcOf(entry?.timeCreated),
                expiresAt = SystemTime.utcOf(member.timeOutEnd),
                remark = if (entry == null) UNKNOWN_AUTHOR else null,
            )
        }
    }

    /** Newest audit entry per target; empty without the right "View Audit Log". */
    private fun auditEntries(guild: Guild, type: ActionType, filter: (AuditLogEntry) -> Boolean = { true }): Map<Long, AuditLogEntry> = try {
        val all = mutableListOf<AuditLogEntry>()
        guild.retrieveAuditLogs().type(type).forEachAsync { all.add(it); all.size < MAX_AUDIT_ENTRIES }.get()
        all.filter(filter).groupBy { it.targetIdLong }.mapValues { (_, list) -> list.maxBy { it.timeCreated } }
    } catch (e: Exception) {
        emptyMap()
    }

    companion object {
        private const val MAX_AUDIT_ENTRIES = 5000
        /** Written into the reason in the system language (`ImportOptions.reasonOf`). */
        val UNKNOWN_AUTHOR = StoredText.of("import.reason.unknown-author")
    }
}
