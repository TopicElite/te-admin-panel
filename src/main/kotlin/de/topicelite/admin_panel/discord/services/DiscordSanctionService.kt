package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserDiscordSanction
import de.topicelite.admin_panel.enums.DiscordSanctionSource
import de.topicelite.admin_panel.enums.DiscordSanctionType
import de.topicelite.admin_panel.repositories.UserDiscordSanctionRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.security.SanctionRateLimiter
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.UserSnowflake
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

/**
 * Discord-Timeout und -Bann: ausführen, aufheben und im Panel protokollieren (`user_discord_sanction`).
 *
 * Drei Wege schreiben hier hinein — Panel ([timeout]/[ban]/…), Spam-Falle ([recordSpamTrapTimeout])
 * und direkt in Discord vergebene Sanktionen über das Audit-Log ([recordTimeoutFromDiscord] …).
 * Jede neue Sanktion und jede Aufhebung geht zusätzlich in den Sanktionschat.
 *
 * Bewusst **ohne** `@Transactional` auf Klassenebene: Die Discord-Aufrufe dauern, eine offene
 * Transaktion hielte so lange eine DB-Verbindung fest. Gespeichert wird erst nach dem Discord-Erfolg.
 */
@Service
class DiscordSanctionService(
    private val discordGateway: DiscordGateway,
    private val repository: UserDiscordSanctionRepository,
    private val userService: UserService,
    private val notificationService: NotificationService,
    private val rateLimiter: SanctionRateLimiter,
    private val bot: BotTexts,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = LoggerFactory.getLogger(DiscordSanctionService::class.java)

    private val sync = DiscordSanctionSync({ guild }, repository, userService, bot)

    /**
     * Ergebnis einer Panel-Aktion; [code] wird als `discordOk`/`discordError`-Parameter an die Seite gereicht
     * (Discord-Antworten übersetzen ihn selbst). [message] ist nur ein englischer Klartext für Logs.
     */
    enum class Result(val code: String, val message: String, val success: Boolean = false) {
        TIMEOUT_SET("timeout", "Discord timeout set.", true),
        TIMEOUT_REMOVED("timeoutRemoved", "Discord timeout removed.", true),
        BANNED("ban", "Banned from the Discord server.", true),
        UNBANNED("unban", "Discord ban lifted.", true),
        SENDING_DISABLED("sendingDisabled", "This instance does not send to Discord."),
        SELF("self", "You can’t sanction yourself or the bot."),
        NOT_IN_GUILD("notInGuild", "The user is not on the Discord server."),
        HIERARCHY("hierarchy", "The bot can’t sanction this user (role equal to or above the bot’s role)."),
        NOT_TIMED_OUT("notTimedOut", "The user has no active Discord timeout."),
        ALREADY_BANNED("alreadyBanned", "The user is already banned from the Discord server."),
        NOT_BANNED("notBanned", "The user is not banned from the Discord server."),
        FAILED("failed", "The Discord action failed. See the server log for details."),
    }

    /** Der aktuelle Stand in Discord — nicht aus der DB, die kennt Sanktionen von vor der Einführung nicht. */
    data class LiveStatus(
        val inGuild: Boolean,
        val timedOutUntil: LocalDateTime?,
        /** `null` = unbekannt (Discord nicht erreichbar oder Bot ohne Bann-Recht). */
        val banned: Boolean?,
        val banReason: String?,
    )

    /**
     * Beweise zu einer Sanktion aus Discord (`/mod`, Kontextmenüs): [links] werden in
     * `UserDiscordSanction.evidence` gespeichert und in der Sanktionschat-Meldung verlinkt, [posted]
     * sind die dafür gesendeten eigenen Nachrichten — scheitert die Discord-Aktion, werden sie wieder
     * gelöscht. [note] = Hinweis für die Meldung (z. B. nicht übernommene Dateien).
     */
    data class Evidence(val links: List<String>, val posted: List<Message> = emptyList(), val note: String? = null)

    /**
     * Sammelt die Beweise erst **nach** allen Vorprüfungen und dem Rate-Limit, aber **vor** der
     * Discord-Aktion — ein Bann mit „Nachrichten löschen“ entfernt sonst die gemeldete Nachricht samt
     * Anhängen, bevor sie kopiert ist. Läuft auf dem Thread des Aufrufers (darf blockieren).
     */
    fun interface EvidenceCollector {
        fun collect(): Evidence
    }

    fun getAllByAffectedUser(user: User): MutableList<UserDiscordSanction> =
        repository.findByAffectedUserOrderByTimeStampDesc(user)

    /** Gehört der Eintrag zu diesem User? Schützt die Revoke-Routen vor einer fremden ID in der URL. */
    fun belongsTo(sanctionId: Long, user: User): Boolean =
        repository.findById(sanctionId).map { it.affectedUser?.id == user.id }.orElse(false)

    fun getLiveStatus(discordId: DiscordId): LiveStatus {
        val member = guild.getMemberById(discordId.value)
        val timedOutUntil = member?.takeIf { it.isTimedOut }?.timeOutEnd?.toUtcDateTime()
        val ban = if (member != null) BanLookup(false) else lookupBan(discordId)
        return LiveStatus(member != null, timedOutUntil, ban.banned, ban.reason)
    }

    fun timeout(affected: User, from: User, reason: String, duration: Duration, evidenceCollector: EvidenceCollector? = null): Result {
        if (!discordGateway.sendsToDiscord()) return Result.SENDING_DISABLED
        if (isSelfOrBot(affected, from)) return Result.SELF
        val member = findMember(affected.discordId) ?: return Result.NOT_IN_GUILD
        if (!guild.selfMember.canInteract(member)) return Result.HIERARCHY
        rateLimiter.checkAndRecord(from.id!!)
        val evidence = collectEvidence(evidenceCollector)
        var applied = false

        return runDiscord("timeout for ${affected.discordIdLong}") {
            member.timeoutFor(duration).reason(auditReason(from, reason)).complete()
            applied = true
            val now = utcNow()
            val saved = repository.save(UserDiscordSanction(
                type = DiscordSanctionType.TIMEOUT,
                source = DiscordSanctionSource.PANEL,
                affectedUser = affected,
                fromUser = from,
                reason = reason,
                timeStamp = now,
                endTimeStamp = now.plus(duration),
                evidence = evidence.links.joinToString("\n"),
            ))
            notificationService.sendDiscordSanction(saved, evidenceDetails(evidence))
            Result.TIMEOUT_SET
        }.also { if (!applied) discardEvidence(evidence) }
    }

    fun removeTimeout(affected: User, by: User, reason: String): Result {
        if (!discordGateway.sendsToDiscord()) return Result.SENDING_DISABLED
        val member = findMember(affected.discordId) ?: return Result.NOT_IN_GUILD
        if (!member.isTimedOut) return Result.NOT_TIMED_OUT
        if (!guild.selfMember.canInteract(member)) return Result.HIERARCHY

        return runDiscord("remove timeout for ${affected.discordIdLong}") {
            member.removeTimeout().reason(auditReason(by, reason)).complete()
            revokeActive(affected, DiscordSanctionType.TIMEOUT, by, reason)
            notificationService.sendDiscordSanctionRevoked(DiscordSanctionType.TIMEOUT, affected, by, reason)
            Result.TIMEOUT_REMOVED
        }
    }

    /** [deleteMessageHours] = Nachrichten der letzten X Stunden löschen (0–168, Discord-Grenze 7 Tage). */
    fun ban(affected: User, from: User, reason: String, deleteMessageHours: Int, evidenceCollector: EvidenceCollector? = null): Result {
        if (!discordGateway.sendsToDiscord()) return Result.SENDING_DISABLED
        if (isSelfOrBot(affected, from)) return Result.SELF
        val member = findMember(affected.discordId)
        if (member != null && !guild.selfMember.canInteract(member)) return Result.HIERARCHY
        if (member == null && isBanned(affected.discordId) == true) return Result.ALREADY_BANNED
        rateLimiter.checkAndRecord(from.id!!)
        val evidence = collectEvidence(evidenceCollector)
        var applied = false

        return runDiscord("ban for ${affected.discordIdLong}") {
            guild.ban(UserSnowflake.fromId(affected.discordIdLong), deleteMessageHours.coerceIn(0, MAX_DELETE_MESSAGE_HOURS), TimeUnit.HOURS)
                .reason(auditReason(from, reason))
                .complete()
            applied = true
            val saved = repository.save(UserDiscordSanction(
                type = DiscordSanctionType.BAN,
                source = DiscordSanctionSource.PANEL,
                affectedUser = affected,
                fromUser = from,
                reason = reason,
                evidence = evidence.links.joinToString("\n"),
            ))
            notificationService.sendDiscordSanction(saved, evidenceDetails(evidence))
            Result.BANNED
        }.also { if (!applied) discardEvidence(evidence) }
    }

    fun unban(affected: User, by: User, reason: String): Result {
        if (!discordGateway.sendsToDiscord()) return Result.SENDING_DISABLED
        if (isBanned(affected.discordId) == false) return Result.NOT_BANNED

        return runDiscord("unban of ${affected.discordIdLong}") {
            guild.unban(UserSnowflake.fromId(affected.discordIdLong)).reason(auditReason(by, reason)).complete()
            revokeActive(affected, DiscordSanctionType.BAN, by, reason)
            notificationService.sendDiscordSanctionRevoked(DiscordSanctionType.BAN, affected, by, reason)
            Result.UNBANNED
        }
    }

    /** Die Spam-Falle hat bereits getimeoutet — hier nur protokollieren und melden. */
    fun recordSpamTrapTimeout(member: Member, trapChannelIdLong: Long, until: OffsetDateTime, messageContent: String, deletedMessages: Int) {
        val affected = userService.checkUserAndCreateByDiscordIdLong(member.discordId, member.user.name) ?: return
        val saved = repository.save(UserDiscordSanction(
            type = DiscordSanctionType.TIMEOUT,
            source = DiscordSanctionSource.SPAM_TRAP,
            affectedUser = affected,
            fromUser = userService.checkAndGetSelfUser(),
            reason = bot.get("bot.community.sanction.spam-trap-reason", trapChannelIdLong.toString()),
            endTimeStamp = until.toUtcDateTime(),
        ))
        val content = messageContent.replace("```", "'''").take(SPAM_CONTENT_MAX).ifBlank { bot.get("bot.community.sanction.spam-no-text") }
        notificationService.sendDiscordSanction(
            saved,
            bot.get("bot.community.sanction.spam-deleted", deletedMessages) + "\n" +
                bot.get("bot.community.sanction.spam-message") + "\n```\n$content\n```",
        )
    }

    fun recordTimeoutFromDiscord(target: DiscordId, targetName: String?, actor: DiscordId, reason: String?, until: OffsetDateTime) {
        val affected = userService.checkUserAndCreateByDiscordIdLong(target, targetName) ?: return
        val saved = repository.save(UserDiscordSanction(
            type = DiscordSanctionType.TIMEOUT,
            source = DiscordSanctionSource.DISCORD,
            affectedUser = affected,
            fromUser = userService.checkUserAndCreateByDiscordIdLong(actor),
            reason = reason.orEmpty().ifBlank { bot.get("bot.community.sanction.no-reason") },
            endTimeStamp = until.toUtcDateTime(),
        ))
        notificationService.sendDiscordSanction(saved)
    }

    fun recordBanFromDiscord(target: DiscordId, targetName: String?, actor: DiscordId, reason: String?) {
        val affected = userService.checkUserAndCreateByDiscordIdLong(target, targetName) ?: return
        val saved = repository.save(UserDiscordSanction(
            type = DiscordSanctionType.BAN,
            source = DiscordSanctionSource.DISCORD,
            affectedUser = affected,
            fromUser = userService.checkUserAndCreateByDiscordIdLong(actor),
            reason = reason.orEmpty().ifBlank { bot.get("bot.community.sanction.no-reason") },
        ))
        notificationService.sendDiscordSanction(saved)
    }

    /** Entbannt bzw. Timeout aufgehoben direkt in Discord. */
    fun recordRevokeFromDiscord(type: DiscordSanctionType, target: DiscordId, targetName: String?, actor: DiscordId, reason: String?) {
        val affected = userService.checkUserAndCreateByDiscordIdLong(target, targetName) ?: return
        val by = userService.checkUserAndCreateByDiscordIdLong(actor) ?: return
        val text = reason.orEmpty().ifBlank { bot.get("bot.community.sanction.revoked-in-discord") }
        revokeActive(affected, type, by, text)
        notificationService.sendDiscordSanctionRevoked(type, affected, by, text)
    }

    /**
     * Gleicht **einen** User mit seinem Live-Status ab (beim Öffnen der Akte): Was in Discord aktiv
     * ist, aber im Panel fehlt, wird nachgetragen; was im Panel aktiv ist, in Discord aber nicht mehr,
     * wird als aufgehoben markiert. Ohne Meldung in den Sanktionschat.
     */
    fun syncUser(user: User, live: LiveStatus) {
        if (!discordGateway.sendsToDiscord()) return
        try {
            sync.syncUser(user, live)
        } catch (e: Exception) {
            logger.warn("Discord sync for ${user.discordIdLong} failed: ${e.message}")
        }
    }

    /** Gleicht den **ganzen** Server ab (Start + nachts, `DiscordSanctionSyncScheduler`). */
    fun syncAll() {
        if (!discordGateway.sendsToDiscord()) return
        sync.syncAll()
    }

    /**
     * Import-Bereich (`ImportWriter`): ein Bann oder Timeout, der in Discord aktiv ist, aber im Panel
     * fehlt. Ohne Meldung in den Sanktionschat; der echte Zeitpunkt ist unbekannt.
     */
    fun recordImported(affected: User, from: User, type: DiscordSanctionType, reason: String, until: LocalDateTime?): UserDiscordSanction =
        repository.save(UserDiscordSanction(
            type = type,
            source = DiscordSanctionSource.IMPORT,
            affectedUser = affected,
            fromUser = from,
            reason = reason,
            timeStamp = utcNow(),
            endTimeStamp = until,
        ))

    /** Markiert alle noch aktiven Einträge des Typs als aufgehoben; abgelaufene Timeouts bleiben unberührt. */
    private fun revokeActive(affected: User, type: DiscordSanctionType, by: User, reason: String) {
        val now = utcNow()
        repository.findByAffectedUserAndTypeAndRevokedFalse(affected, type)
            .filter { it.endTimeStamp == null || it.endTimeStamp!!.isAfter(now) }
            .forEach {
                it.revoked = true
                it.revokedDateTime = now
                it.revokedBy = by
                it.revokedReason = reason
                repository.save(it)
            }
    }

    private fun collectEvidence(collector: EvidenceCollector?): Evidence {
        if (collector == null) return Evidence(emptyList())
        return try {
            collector.collect()
        } catch (e: Exception) {
            logger.warn("Evidence for the Discord sanction not taken over: ${e.javaClass.simpleName}: ${e.message}")
            Evidence(emptyList(), note = bot.get("bot.community.sanction.evidence-failed"))
        }
    }

    /** Zusatzzeilen für die Sanktionschat-Meldung; `null` ohne Beweise. */
    private fun evidenceDetails(evidence: Evidence): String? {
        val lines = mutableListOf<String>()
        if (evidence.links.isNotEmpty()) {
            lines += bot.get("bot.community.sanction.evidence", evidence.links.mapIndexed { i, link -> "[${i + 1}]($link)" }.joinToString(" · "))
        }
        evidence.note?.let { lines += it }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /** Discord-Aktion gescheitert → eigene Beweis-Nachrichten wieder entfernen (keine Waisen im Sanktionschat). */
    private fun discardEvidence(evidence: Evidence) {
        evidence.posted.forEach { message ->
            message.delete().queue(null) { logger.warn("Evidence message ${message.id} not deleted: ${it.message}") }
        }
    }

    private fun isSelfOrBot(affected: User, from: User) =
        affected.discordIdLong == from.discordIdLong || affected.discordIdLong == guild.selfMember.idLong

    private fun findMember(discordId: DiscordId): Member? =
        guild.getMemberById(discordId.value) ?: try {
            guild.retrieveMemberById(discordId.value).complete()
        } catch (e: Exception) {
            null
        }

    private fun isBanned(discordId: DiscordId): Boolean? = lookupBan(discordId).banned

    /** [banned] `null` = unbekannt (Discord nicht erreichbar oder Bot ohne Bann-Recht). */
    private class BanLookup(val banned: Boolean?, val reason: String? = null)

    private fun lookupBan(discordId: DiscordId): BanLookup = try {
        val ban = guild.retrieveBan(UserSnowflake.fromId(discordId.value)).timeout(BAN_LOOKUP_TIMEOUT_SECONDS, TimeUnit.SECONDS).complete()
        BanLookup(true, ban.reason)
    } catch (e: ErrorResponseException) {
        BanLookup(if (e.errorResponse == ErrorResponse.UNKNOWN_BAN) false else null)
    } catch (e: Exception) {
        BanLookup(null)
    }

    /** Im Discord-Audit-Log steht sonst nur der Bot — so sieht man dort, wer im Panel geklickt hat. */
    private fun auditReason(by: User, reason: String) = "${by.username} (Panel): $reason".take(MAX_AUDIT_REASON)

    private fun runDiscord(what: String, action: () -> Result): Result = try {
        action()
    } catch (e: Exception) {
        logger.warn("Discord sanction failed ($what): ${e.javaClass.simpleName}: ${e.message}")
        Result.FAILED
    }

    private fun OffsetDateTime.toUtcDateTime(): LocalDateTime = SystemTime.fromInstant(toInstant())

    private companion object {
        const val BAN_LOOKUP_TIMEOUT_SECONDS = 5L
        /** Discords Grenze: Nachrichten der letzten 7 Tage. */
        const val MAX_DELETE_MESSAGE_HOURS = 168
        /** Discords Grenze für den Grund im Audit-Log. */
        const val MAX_AUDIT_REASON = 512
        const val SPAM_CONTENT_MAX = 1000
    }
}
