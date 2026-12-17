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
 * Discord timeout and ban: apply, revoke and record in the panel (`user_discord_sanction`).
 *
 * Three paths write here: the panel ([timeout]/[ban]/…), the spam trap ([recordSpamTrapTimeout])
 * and sanctions given directly in Discord via the audit log ([recordTimeoutFromDiscord] …).
 * Every new sanction and every revocation also goes to the sanction chat.
 *
 * Deliberately **without** class-level `@Transactional`: the Discord calls take time and an open
 * transaction would hold a DB connection that long. Saving happens only after Discord succeeded.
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
     * Result of a panel action; [code] is passed to the page as `discordOk`/`discordError` parameter
     * (Discord replies translate it themselves). [message] is only an English plain text for logs.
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

    /** The current state in Discord, not from the DB, which does not know sanctions from before recording started. */
    data class LiveStatus(
        val inGuild: Boolean,
        val timedOutUntil: LocalDateTime?,
        /** `null` = unknown (Discord unreachable or bot without ban permission). */
        val banned: Boolean?,
        val banReason: String?,
    )

    /**
     * Evidence for a sanction from Discord (`/mod`, context menus): [links] are stored in
     * `UserDiscordSanction.evidence` and linked in the sanction chat post, [posted] are our own
     * messages sent for it; if the Discord action fails they are deleted again. [note] = hint for
     * the post (e.g. files not taken over).
     */
    data class Evidence(val links: List<String>, val posted: List<Message> = emptyList(), val note: String? = null)

    /**
     * Collects the evidence only **after** all pre-checks and the rate limit, but **before** the
     * Discord action: a ban with "delete messages" would otherwise remove the reported message and
     * its attachments before they are copied. Runs on the caller's thread (may block).
     */
    fun interface EvidenceCollector {
        fun collect(): Evidence
    }

    fun getAllByAffectedUser(user: User): MutableList<UserDiscordSanction> =
        repository.findByAffectedUserOrderByTimeStampDesc(user)

    /** Does the entry belong to this user? Protects the revoke routes from a foreign ID in the URL. */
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

    /** [deleteMessageHours] = delete messages of the last X hours (0–168, Discord limit 7 days). */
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

    /** The spam trap already applied the timeout; only record and report here. */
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

    /** Unbanned or timeout removed directly in Discord. */
    fun recordRevokeFromDiscord(type: DiscordSanctionType, target: DiscordId, targetName: String?, actor: DiscordId, reason: String?) {
        val affected = userService.checkUserAndCreateByDiscordIdLong(target, targetName) ?: return
        val by = userService.checkUserAndCreateByDiscordIdLong(actor) ?: return
        val text = reason.orEmpty().ifBlank { bot.get("bot.community.sanction.revoked-in-discord") }
        revokeActive(affected, type, by, text)
        notificationService.sendDiscordSanctionRevoked(type, affected, by, text)
    }

    /**
     * Syncs **one** user with their live status (when the record is opened): what is active in
     * Discord but missing in the panel is added; what is active in the panel but no longer in
     * Discord is marked revoked. No post in the sanction chat.
     */
    fun syncUser(user: User, live: LiveStatus) {
        if (!discordGateway.sendsToDiscord()) return
        try {
            sync.syncUser(user, live)
        } catch (e: Exception) {
            logger.warn("Discord sync for ${user.discordIdLong} failed: ${e.message}")
        }
    }

    /** Syncs the **whole** server (startup + nightly, `DiscordSanctionSyncScheduler`). */
    fun syncAll() {
        if (!discordGateway.sendsToDiscord()) return
        sync.syncAll()
    }

    /**
     * Import (`ImportWriter`): a ban or timeout active in Discord but missing in the panel.
     * No post in the sanction chat; the real time is unknown.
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

    /** Marks all still active entries of the type as revoked; expired timeouts stay untouched. */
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

    /** Extra lines for the sanction chat post; `null` without evidence. */
    private fun evidenceDetails(evidence: Evidence): String? {
        val lines = mutableListOf<String>()
        if (evidence.links.isNotEmpty()) {
            lines += bot.get("bot.community.sanction.evidence", evidence.links.mapIndexed { i, link -> "[${i + 1}]($link)" }.joinToString(" · "))
        }
        evidence.note?.let { lines += it }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /** Discord action failed → remove our own evidence messages again (no orphans in the sanction chat). */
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

    /** [banned] `null` = unknown (Discord unreachable or bot without ban permission). */
    private class BanLookup(val banned: Boolean?, val reason: String? = null)

    private fun lookupBan(discordId: DiscordId): BanLookup = try {
        val ban = guild.retrieveBan(UserSnowflake.fromId(discordId.value)).timeout(BAN_LOOKUP_TIMEOUT_SECONDS, TimeUnit.SECONDS).complete()
        BanLookup(true, ban.reason)
    } catch (e: ErrorResponseException) {
        BanLookup(if (e.errorResponse == ErrorResponse.UNKNOWN_BAN) false else null)
    } catch (e: Exception) {
        BanLookup(null)
    }

    /** Otherwise the Discord audit log shows only the bot; this shows who clicked in the panel. */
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
        /** Discord's limit: messages of the last 7 days. */
        const val MAX_DELETE_MESSAGE_HOURS = 168
        /** Discord's limit for the reason in the audit log. */
        const val MAX_AUDIT_REASON = 512
        const val SPAM_CONTENT_MAX = 1000
    }
}
