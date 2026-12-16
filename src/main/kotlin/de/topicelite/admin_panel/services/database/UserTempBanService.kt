package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.dataimport.ImportedSanction
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserTempBan
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.exceptions.UserTempBanNotFoundException
import de.topicelite.admin_panel.models.TxAdminBanEvent
import de.topicelite.admin_panel.repositories.UserTempBanRepository
import de.topicelite.admin_panel.services.security.SanctionRateLimiter
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

@Service
@Transactional
class UserTempBanService(
    private val userTempBanRepository: UserTempBanRepository,
    private val userService: UserService,
    private val fiveMUserService: FiveMUserService,
    private val fiveMApiService: FiveMApiService,
    private val notificationService: NotificationService,
    private val rateLimiter: SanctionRateLimiter,
    private val templates: DiscordTemplateService,
) {

    private val logger = LoggerFactory.getLogger(UserTempBanService::class.java)

    private companion object {
        /** Lua `tostring(nil)`: counts as no anti-cheat id, as at `UserBanService`. */
        const val LUA_NIL = "nil"
    }

    fun getAll(): List<UserTempBan> {
        return userTempBanRepository.findAll().toList()
    }

    fun getAllByAffectedUser(affectedUser: User): MutableList<UserTempBan> {
        return userTempBanRepository.findByAffectedUserOrderByTimeStampDesc(affectedUser)
    }

    fun getAllByFromUser(fromUser: User): MutableList<UserTempBan> {
        return userTempBanRepository.findByFromUserOrderByTimeStampDesc(fromUser)
    }

    fun save(userTempBan: UserTempBan): UserTempBan {
        return userTempBanRepository.save(userTempBan)
    }

    fun getById(id: Long): UserTempBan {
        return userTempBanRepository.findById(id).orElseThrow { UserTempBanNotFoundException() }
    }

    fun getByTxAdminId(txAdminID: String): MutableList<UserTempBan> {
        return userTempBanRepository.findByTxAdminId(txAdminID)
    }

    fun executeTempBan(affectedUser: User, fromUser: User, reason: String, endTimeStamp: LocalDateTime): String {
        rateLimiter.checkAndRecord(fromUser.id!!)
        val saved = save(UserTempBan(
            affectedUser,
            fromUser,
            reason,
            endTimeStamp,
        ))
        notificationService.sendUserTempBanned(saved)

        val kickText = templates.gameText(GameTextKind.KICK_TEMP_BAN, mapOf(
            "reason" to reason.ifBlank { "–" },
            "until" to templates.dateTimeWithZone(endTimeStamp),
            "remaining" to templates.durationLong(Duration.between(utcNow(), endTimeStamp)),
        ))
        val response = fiveMApiService.postKickPlayer(affectedUser.fiveMUser?.activeId, DiscordId.orNull(affectedUser.discordIdLong), kickText, fromUser.username)
        return if (response)
            "Erfolgreich: Spieler wurde gekickt."
        else
            "Fehler: Spieler konnte nicht gekickt werden"
    }

    fun revokeTempBan(id: Long, revokedBy: User, reason: String): Boolean {
        return try {
            revokeSingle(getById(id), revokedBy, reason)
            true
        } catch (e: UserTempBanNotFoundException) {
            false
        }
    }

    private fun revokeSingle(tempBan: UserTempBan, revokedBy: User, reason: String) {
        tempBan.revoked = true
        tempBan.revokedDateTime = utcNow()
        tempBan.revokedBy = revokedBy
        tempBan.revokedReason = reason
        if (needsAntiCheatUnban(tempBan)) {
            // Imported with the anti-cheat's ban id: lifted in the panel only would leave the player banned there
            val result = fiveMApiService.postAntiCheatUnban(tempBan.antiCheatId!!, reason)
            tempBan.antiCheatUnbanStatus = result.status
            tempBan.antiCheatUnbanError = result.error?.take(UserBanService.ANTI_CHEAT_ERROR_MAX_LENGTH)
            if (result.status == AntiCheatUnbanStatus.FAILED)
                logger.error("Revoke: anti-cheat unban FAILED for tempBanId={}, antiCheatId={} ({})", tempBan.id, tempBan.antiCheatId, result.error)
        }

        save(tempBan)
    }

    /** Has an anti-cheat ban id that lifting needs to send on; never a copy (the id belongs to the original). */
    fun needsAntiCheatUnban(tempBan: UserTempBan): Boolean =
        tempBan.copiedFromBan == null && !tempBan.antiCheatId.isNullOrBlank() && tempBan.antiCheatId != LUA_NIL

    fun revokeAllRelatedTempBans(tempBan: UserTempBan, revokedBy: User, reason: String) {
        val root = findRootTempBan(tempBan)
        revokeSingle(root, revokedBy, reason)
        revokeDescendants(root, revokedBy, reason)
    }

    /** Is [tempBan] a ban-evasion copy or the original of one? Only then does "revoke linked bans" change anything. */
    fun hasLinkedBans(tempBan: UserTempBan): Boolean =
        tempBan.copiedFromBan != null || userTempBanRepository.existsByCopiedFromBan(tempBan)

    private fun findRootTempBan(tempBan: UserTempBan): UserTempBan {
        var current = tempBan
        while (current.copiedFromBan != null) current = current.copiedFromBan!!
        return current
    }

    private fun revokeDescendants(tempBan: UserTempBan, revokedBy: User, reason: String) {
        userTempBanRepository.findByCopiedFromBan(tempBan).forEach { copy ->
            revokeSingle(copy, revokedBy, reason)
            revokeDescendants(copy, revokedBy, reason)
        }
    }

    /** Import-Bereich (`ImportWriter`): ein Temp-Ban aus einem anderen System, ohne Discord-Meldung und Kick. */
    fun createImported(sanction: ImportedSanction, until: LocalDateTime, txAdminId: String?, antiCheatId: String? = null): UserTempBan = save(UserTempBan(
        affectedUser = sanction.affected,
        fromUser = sanction.from,
        reason = sanction.reason,
        timeStamp = sanction.at,
        endTimeStamp = until,
        txAdminId = txAdminId,
        antiCheatId = antiCheatId?.trim()?.takeIf { it.isNotEmpty() },
        revoked = sanction.revocation != null,
        revokedDateTime = sanction.revocation?.at,
        revokedBy = sanction.revocation?.by,
        revokedReason = sanction.revocation?.reason,
    ))

    /** [at]/[delayed] wie bei `UserBanService.saveAPITxAdminBan`. */
    fun saveAPITxAdminTempBan(event: TxAdminBanEvent, at: LocalDateTime = utcNow(), delayed: Boolean = false): Boolean {
        val affectedUsers = fiveMUserService.findUsersByIds(event.targetIds?: emptyList(), event.targetHwids?: emptyList())
        if (affectedUsers.isEmpty()) return false

        val (fromUser, reason) = userService.txAdminAuthorship(event, "TempBan", logger)
        affectedUsers.forEach { affectedUser ->
            val userTempBan = UserTempBan(
                affectedUser = affectedUser,
                fromUser = fromUser,
                reason = reason,
                timeStamp = at,
                endTimeStamp = SystemTime.fromInstant(Instant.ofEpochSecond(event.expiration!!)),
                txAdminId = event.actionId,
            )

            val saved = save(userTempBan)
            notificationService.sendUserTempBanned(saved, if (delayed) at else null)
            logger.info("Ban: ${event.actionId} | Imported for user: ${affectedUser.username}")
        }
        return true
    }

    /** Auch eine aufgehobene Kopie zählt: derselbe Original-Ban wird nicht zweimal kopiert. */
    fun findCopiedBanForBan(affectedUser: User, originalBan: UserTempBan): UserTempBan? {
        return userTempBanRepository.findByAffectedUserAndCopiedFromBan(affectedUser, originalBan)
    }

    /** Ban-Evasion: Kopie für ein weiteres Konto, ohne txAdmin-ID (die gehört dem Original). */
    fun copyBanForUser(originalBan: UserTempBan, targetUser: User): UserTempBan {
        val copiedBan = UserTempBan(
            affectedUser = targetUser,
            fromUser = originalBan.fromUser,
            reason = originalBan.reason,
            timeStamp = utcNow(),
            endTimeStamp = originalBan.endTimeStamp,
            copiedFromBan = originalBan,
            txAdminId = null,
        )
        val saved = save(copiedBan)
        notificationService.sendUserTempBanned(saved)
        return saved
    }

    /** Aktiv = nicht aufgehoben und nicht abgelaufen. */
    fun hasActiveTempBan(user: User): Boolean {
        return userTempBanRepository.existsActiveTempBan(user, utcNow())
    }

    fun getActiveTempBan(user: User): UserTempBan? {
        return userTempBanRepository.findFirstActiveTempBan(user, utcNow())
    }

    fun getActiveTempBans(user: User): List<UserTempBan> {
        return userTempBanRepository.findActiveTempBans(user, utcNow())
    }
}