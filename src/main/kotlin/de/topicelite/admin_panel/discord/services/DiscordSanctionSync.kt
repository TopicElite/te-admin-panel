package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserDiscordSanction
import de.topicelite.admin_panel.enums.DiscordSanctionSource
import de.topicelite.admin_panel.enums.DiscordSanctionType
import de.topicelite.admin_panel.repositories.UserDiscordSanctionRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.audit.AuditLogKey
import net.dv8tion.jda.api.entities.Guild
import org.slf4j.LoggerFactory
import java.time.LocalDateTime

/**
 * Abgleich der Panel-Einträge mit dem Stand in Discord ([DiscordSanctionService.syncUser],
 * [DiscordSanctionService.syncAll]): Fehlendes nachtragen, Veraltetes als aufgehoben markieren.
 * Ohne Meldung in den Sanktionschat — das ist Buchhaltung, keine neue Sanktion.
 */
internal class DiscordSanctionSync(
    private val guild: () -> Guild,
    private val repository: UserDiscordSanctionRepository,
    private val userService: UserService,
    private val bot: BotTexts,
) {
    private val logger = LoggerFactory.getLogger(DiscordSanctionService::class.java)

    /** Wer eine Sanktion vergeben hat, laut Audit-Log (hält Discord nur 45 Tage vor). */
    private data class AuditActor(val actor: DiscordId?, val reason: String?)

    fun syncUser(user: User, live: DiscordSanctionService.LiveStatus) {
        val now = utcNow()
        val activeTimeouts = activeRecords(user, DiscordSanctionType.TIMEOUT, now)
        if (live.timedOutUntil != null && activeTimeouts.isEmpty()) {
            val actor = auditActors(ActionType.MEMBER_UPDATE)[user.discordIdLong]
            importRecord(user, DiscordSanctionType.TIMEOUT, actor, live.timedOutUntil)
        } else if (live.inGuild && live.timedOutUntil == null && activeTimeouts.isNotEmpty()) {
            revokeStale(activeTimeouts)
        }

        val activeBans = activeRecords(user, DiscordSanctionType.BAN, now)
        if (live.banned == true && activeBans.isEmpty()) {
            val actor = auditActors(ActionType.BAN)[user.discordIdLong]
            importRecord(user, DiscordSanctionType.BAN, withFallbackReason(actor, live.banReason), null)
        } else if (live.banned == false && activeBans.isNotEmpty()) {
            revokeStale(activeBans)
        }
    }

    /** Alle aktiven Banns und Timeouts in Discord gegen die aktiven Einträge im Panel. */
    fun syncAll() {
        val count = SyncCount()
        try {
            syncBans(count)
        } catch (e: Exception) {
            logger.warn("Discord sync of bans failed: ${e.message}")
        }
        try {
            syncTimeouts(count)
        } catch (e: Exception) {
            logger.warn("Discord sync of timeouts failed: ${e.message}")
        }
        logger.info("Discord sync: ${count.imported} added, ${count.revoked} marked as revoked")
    }

    private class SyncCount {
        var imported = 0
        var revoked = 0
    }

    private fun syncBans(count: SyncCount) {
        // forEachAsync holt alle Seiten (complete() nur die erste). NICHT takeRemainingAsync(Int.MAX_VALUE):
        // das legt vorab eine Liste dieser Größe an und endet in einem OutOfMemoryError.
        val bans = mutableListOf<Guild.Ban>()
        guild().retrieveBanList().forEachAsync { bans.add(it); true }.get()
        val bannedIds = bans.map { it.user.idLong }.toSet()
        val banActors = auditActors(ActionType.BAN)
        val activeByUser = repository.findByTypeAndRevokedFalse(DiscordSanctionType.BAN)
            .groupBy { it.affectedUser?.discordIdLong }
        bans.filterNot { activeByUser.containsKey(it.user.idLong) }.forEach { ban ->
            importRecord(bannedUser(ban), DiscordSanctionType.BAN, withFallbackReason(banActors[ban.user.idLong], ban.reason), null)
            count.imported++
        }
        val stale = activeByUser.filterKeys { it != null && it !in bannedIds }.values.flatten()
        revokeStale(stale)
        count.revoked += stale.size
    }

    /**
     * Bewusst nicht `checkUserAndCreateByDiscordIdLong`: das fragt für jeden Gebannten (= Nicht-Mitglied)
     * einzeln Discord ab und läuft bei vielen Banns ins Ratelimit.
     */
    private fun bannedUser(ban: Guild.Ban): User =
        userService.getUserByDiscordIdLong(ban.user.discordId)
            ?: userService.save(User(ban.user.name, ban.user.idLong, ban.user.name, bot = ban.user.isBot || ban.user.isSystem))

    /**
     * Nur Mitglieder können einen Timeout haben. `loadMembers` statt `guild.members`: direkt nach dem
     * Start ist der Cache evtl. unvollständig — fehlende Mitglieder hielte der Abgleich für „nicht mehr
     * getimeoutet" und höbe ihre Einträge fälschlich auf.
     */
    private fun syncTimeouts(count: SyncCount) {
        val now = utcNow()
        val timedOut = guild().loadMembers().get().filter { it.isTimedOut }
        val timedOutIds = timedOut.map { it.idLong }.toSet()
        val timeoutActors = auditActors(ActionType.MEMBER_UPDATE)
        val activeByUser = repository.findByTypeAndRevokedFalse(DiscordSanctionType.TIMEOUT)
            .filter { it.endTimeStamp?.isAfter(now) == true }
            .groupBy { it.affectedUser?.discordIdLong }
        timedOut.filterNot { activeByUser.containsKey(it.idLong) }.forEach { member ->
            val user = userService.checkUserAndCreateByDiscordIdLong(member.discordId, member.user.name) ?: return@forEach
            importRecord(user, DiscordSanctionType.TIMEOUT, timeoutActors[member.idLong], member.timeOutEnd?.let { SystemTime.fromInstant(it.toInstant()) })
            count.imported++
        }
        val stale = activeByUser.filterKeys { it != null && it !in timedOutIds }.values.flatten()
        revokeStale(stale)
        count.revoked += stale.size
    }

    private fun withFallbackReason(actor: AuditActor?, reason: String?): AuditActor =
        actor?.copy(reason = actor.reason ?: reason) ?: AuditActor(null, reason)

    /** Letzte Audit-Log-Einträge des Typs, je Ziel der jüngste. Leer, wenn das Recht fehlt. */
    private fun auditActors(type: ActionType): Map<Long, AuditActor> = try {
        guild().retrieveAuditLogs().type(type).limit(AUDIT_LOOKBACK).complete()
            .filter { type != ActionType.MEMBER_UPDATE || it.getChangeByKey(AuditLogKey.MEMBER_TIME_OUT) != null }
            .groupBy { it.targetIdLong }
            .mapValues { (_, entries) -> entries.first().let { AuditActor(DiscordId.orNull(it.userIdLong), it.reason) } }
    } catch (e: Exception) {
        emptyMap()
    }

    private fun importRecord(user: User, type: DiscordSanctionType, actor: AuditActor?, until: LocalDateTime?) {
        val fromUser = actor?.actor?.let { userService.getUserByDiscordIdLong(it) ?: userService.checkUserAndCreateByDiscordIdLong(it) }
            ?: userService.checkAndGetSelfUser()
        repository.save(UserDiscordSanction(
            type = type,
            source = DiscordSanctionSource.IMPORT,
            affectedUser = user,
            fromUser = fromUser,
            reason = actor?.reason.orEmpty().ifBlank { bot.get("bot.community.sanction.reason-unknown") },
            // Der echte Zeitpunkt ist unbekannt (Discord liefert ihn beim Bann nicht mit).
            timeStamp = utcNow(),
            endTimeStamp = until,
        ))
    }

    private fun activeRecords(user: User, type: DiscordSanctionType, now: LocalDateTime) =
        repository.findByAffectedUserAndTypeAndRevokedFalse(user, type)
            .filter { it.endTimeStamp == null || it.endTimeStamp!!.isAfter(now) }

    /** In Discord nicht mehr aktiv (z. B. aufgehoben, während der Bot offline war). */
    private fun revokeStale(records: List<UserDiscordSanction>) {
        if (records.isEmpty()) return
        val self = userService.checkAndGetSelfUser()
        val now = utcNow()
        records.forEach {
            it.revoked = true
            it.revokedDateTime = now
            it.revokedBy = self
            it.revokedReason = bot.get("bot.community.sanction.sync-revoked")
            repository.save(it)
        }
    }

    private companion object {
        /** Discords Höchstzahl je Audit-Log-Abruf. */
        const val AUDIT_LOOKBACK = 100
    }
}
