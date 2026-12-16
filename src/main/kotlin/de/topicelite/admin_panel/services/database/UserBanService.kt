package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.branding.Branding
import de.topicelite.admin_panel.dataimport.ImportedSanction
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.exceptions.UserBanNotFoundException
import de.topicelite.admin_panel.models.AnticheatBanEvent
import de.topicelite.admin_panel.models.TxAdminBanEvent
import de.topicelite.admin_panel.repositories.UserBanRepository
import de.topicelite.admin_panel.services.security.SanctionRateLimiter
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.LocalDateTime

/**
 * Perm-Banns anlegen (UI, Sicherheit, txAdmin, Anti-Cheat, Ban-Evasion, Import) und aufheben, im
 * Panel und bei WaveShield. Tiefe: `docs/handbook/sanctions.md`.
 */
@Service
@Transactional
class UserBanService(
    private val userBanRepository: UserBanRepository,
    private val userService: UserService,
    private val fiveMUserService: FiveMUserService,
    private val fiveMApiService: FiveMApiService,
    private val notificationService: NotificationService,
    private val rateLimiter: SanctionRateLimiter,
    private val branding: Branding,
    private val templates: DiscordTemplateService,
) {
    companion object {
        /** Endung des Grunds bei Banns des Anti-Cheats; `BanMassRevokeService.classify` erkennt die Quelle daran. */
        internal const val ANTI_CHEAT_REASON_SUFFIX = "Durchgeführt vom AntiCheat"
        internal const val ANTI_CHEAT_ERROR_MAX_LENGTH = 1000
        /** Lua `tostring(nil)` liefert den Text "nil" — gilt als fehlende WaveShield-ID. */
        private const val LUA_NIL = "nil"
    }

    private val logger = LoggerFactory.getLogger(UserBanService::class.java)

    fun getAll(): List<UserBan> {
        return userBanRepository.findAll().toList()
    }

    fun getAllByAffectedUser(affectedUser: User): MutableList<UserBan> {
        return userBanRepository.findByAffectedUserOrderByTimeStampDesc(affectedUser)
    }

    fun getAllByFromUser(fromUser: User): MutableList<UserBan> {
        return userBanRepository.findByFromUserOrderByTimeStampDesc(fromUser)
    }

    fun save(userBan: UserBan): UserBan {
        return userBanRepository.save(userBan)
    }

    fun getById(id: Long): UserBan {
        return userBanRepository.findById(id).orElseThrow { UserBanNotFoundException() }
    }

    fun getByTxAdminId(txAdminID: String): MutableList<UserBan> {
        return userBanRepository.findByTxAdminId(txAdminID)
    }

    /**
     * Ban aus der UI. Ist der Spieler online, bannt und kickt ihn der Anti-Cheat; dessen Antwort
     * findet den Ban über seine ID (`correlationId`), deshalb wird zuerst gespeichert.
     */
    fun executeBan(affectedUser: User, fromUser: User, reason: String): String {
        rateLimiter.checkAndRecord(fromUser.id!!)
        val userBan = save(UserBan(
            affectedUser,
            fromUser,
            reason,
        ))
        afterCommit { notificationService.sendUserPermBanned(userBan) }

        val activeId = affectedUser.fiveMUser?.activeId
        if (!activeId.isNullOrEmpty() && userBan.id != null) {
            requestAntiCheatBan(userBan.id!!, activeId, affectedUser, reason)
            return "Erfolgreich: Spieler wurde gebannt und vom Anticheat gekickt."
        }

        val response = fiveMApiService.postKickPlayer(activeId, DiscordId.orNull(affectedUser.discordIdLong), kickText(reason), fromUser.username)
        return if (response)
            "Erfolgreich: Spieler wurde gebannt."
        else
            "Fehler: Spieler konnte nicht gekickt werden"
    }

    /**
     * Erst nach dem Commit senden: Schickt der Anti-Cheat sein Ban-Ereignis zurück, muss der Ban
     * schon sichtbar sein, sonst entsteht ein zweiter.
     */
    private fun requestAntiCheatBan(banId: Long, activeId: String, affectedUser: User, reason: String) {
        logger.info("Player is online (activeId: $activeId) - triggering anticheat ban with correlationId: $banId")
        afterCommit {
            val dispatched = fiveMApiService.postAntiCheatBan(
                source = activeId,
                discordId = DiscordId.orNull(affectedUser.discordIdLong),
                reason = kickText(reason),
                correlationId = banId
            )
            if (dispatched)
                logger.info("AntiCheat ban request sent to FiveM (correlationId: $banId, discordId: ${affectedUser.discordIdLong}) - waiting for ban event with antiCheatId")
            else
                logger.warn("AntiCheat ban request to FiveM failed (correlationId: $banId, discordId: ${affectedUser.discordIdLong}) - antiCheatId will probably not be set")
        }
    }

    private fun kickText(reason: String): String =
        templates.gameText(GameTextKind.KICK_BAN, mapOf("reason" to reason.ifBlank { "–" }))

    private fun afterCommit(action: () -> Unit) {
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() {
                action()
            }
        })
    }

    /** @return der aufgehobene Ban (mit [UserBan.antiCheatUnbanStatus]) oder `null`, wenn es ihn nicht gibt. */
    fun revokeBan(id: Long, revokedBy: User, reason: String): UserBan? {
        return try {
            revokeSingle(getById(id), revokedBy, reason)
        } catch (e: UserBanNotFoundException) {
            null
        }
    }

    /** Hat der Ban eine WaveShield-ID, die ein Entbannen dort braucht? Kopien nie (die ID gehört dem Original). */
    fun needsAntiCheatUnban(ban: UserBan): Boolean =
        ban.copiedFromBan == null && !ban.antiCheatId.isNullOrEmpty() && ban.antiCheatId != LUA_NIL

    private fun revokeSingle(ban: UserBan, revokedBy: User, reason: String): UserBan {
        revokePanelOnly(ban, revokedBy, reason)

        if (needsAntiCheatUnban(ban)) {
            logger.info("Revoke: Triggering Anticheat unban for antiCheatId: ${ban.antiCheatId}")
            applyAntiCheatUnban(ban, fiveMApiService.postAntiCheatUnban(ban.antiCheatId!!, reason))
        } else if (ban.copiedFromBan != null) {
            logger.info("Revoke: Skipping Anticheat unban - this is a copied ban (original ban id: ${ban.copiedFromBan?.id})")
        }
        return ban
    }

    /**
     * Hebt nur die Panel-Sperre auf. Die Massen-Entbannung schickt WaveShield danach selbst, je ID
     * **einmal** (eine WaveShield-ID kann mehrere Panel-Konten treffen) und gedrosselt.
     */
    fun revokePanelOnly(ban: UserBan, revokedBy: User, reason: String): UserBan {
        ban.revoked = true
        ban.revokedDateTime = utcNow()
        ban.revokedBy = revokedBy
        ban.revokedReason = reason
        ban.antiCheatUnbanStatus = if (needsAntiCheatUnban(ban)) AntiCheatUnbanStatus.PENDING else AntiCheatUnbanStatus.NO_ID
        ban.antiCheatUnbanError = null
        return save(ban)
    }

    fun applyAntiCheatUnban(ban: UserBan, result: FiveMApiService.AntiCheatUnbanResult): UserBan {
        ban.antiCheatUnbanStatus = result.status
        ban.antiCheatUnbanError = result.error?.take(ANTI_CHEAT_ERROR_MAX_LENGTH)
        if (result.status == AntiCheatUnbanStatus.FAILED)
            logger.error("Revoke: Anticheat unban FAILED for banId=${ban.id}, antiCheatId=${ban.antiCheatId} - player is still banned in the anticheat! (${result.error})")
        return save(ban)
    }

    /**
     * „Erneut senden“ aus der Akte: nur für einen aufgehobenen Ban, dessen WaveShield-Entbannung
     * fehlschlug. Andere Panel-Banns mit **derselben** WaveShield-ID bekommen das Ergebnis mit.
     */
    fun retryAntiCheatUnban(id: Long): UserBan? {
        val ban = userBanRepository.findById(id).orElse(null) ?: return null
        if (!ban.revoked || !needsAntiCheatUnban(ban) || ban.antiCheatUnbanStatus != AntiCheatUnbanStatus.FAILED) return ban
        val result = fiveMApiService.postAntiCheatUnban(ban.antiCheatId!!, ban.revokedReason ?: "Entbannt über ${branding.panelName}")
        userBanRepository.findByAntiCheatId(ban.antiCheatId!!)
            .filter { it.revoked && it.antiCheatUnbanStatus == AntiCheatUnbanStatus.FAILED }
            .forEach { applyAntiCheatUnban(it, result) }
        return applyAntiCheatUnban(ban, result)
    }

    /** @return alle aufgehobenen Banns (Original + Kopien) — der Controller prüft daran das WaveShield-Ergebnis. */
    fun revokeAllRelatedBans(ban: UserBan, revokedBy: User, reason: String): List<UserBan> {
        val root = findRootBan(ban)
        val revoked = mutableListOf(revokeSingle(root, revokedBy, reason))
        revokeDescendants(root, revokedBy, reason, revoked)
        return revoked
    }

    private fun findRootBan(ban: UserBan): UserBan {
        var current = ban
        while (current.copiedFromBan != null) current = current.copiedFromBan!!
        return current
    }

    private fun revokeDescendants(ban: UserBan, revokedBy: User, reason: String, collected: MutableList<UserBan>) {
        userBanRepository.findByCopiedFromBan(ban).forEach { copy ->
            collected += revokeSingle(copy, revokedBy, reason)
            revokeDescendants(copy, revokedBy, reason, collected)
        }
    }

    /** Alle Ban-Evasion-Kopien unterhalb von [ban], rekursiv. */
    /** Is [ban] a ban-evasion copy or the original of one? Only then does "revoke linked bans" change anything. */
    fun hasLinkedBans(ban: UserBan): Boolean =
        ban.copiedFromBan != null || userBanRepository.existsByCopiedFromBan(ban)

    fun findAllCopies(ban: UserBan): List<UserBan> =
        userBanRepository.findByCopiedFromBan(ban).flatMap { listOf(it) + findAllCopies(it) }

    /**
     * [at] = echter Zeitpunkt aus FiveM; [delayed] = nachgeliefert (Ereignis-Warteschlange) — die
     * Discord-Meldung kommt dann trotzdem, aber als nachgeliefert beschriftet.
     */
    fun saveAPITxAdminBan(event: TxAdminBanEvent, at: LocalDateTime = utcNow(), delayed: Boolean = false): Boolean {
        val affectedUsers = fiveMUserService.findUsersByIds(event.targetIds?: emptyList(), event.targetHwids?: emptyList())
        if (affectedUsers.isEmpty()) return false

        val (author, reason) = userService.txAdminAuthorship(event, "Ban", logger)
        saveEach(affectedUsers, event.actionId, at, delayed) { affectedUser ->
            UserBan(
                affectedUser = affectedUser,
                fromUser = author,
                reason = reason,
                timeStamp = at,
                txAdminId = event.actionId,
            )
        }
        return true
    }

    /**
     * [at]/[delayed] wie bei [saveAPITxAdminBan]. Mit `correlationId` hat das Panel den Ban selbst
     * angestoßen ([executeBan]); dann bekommt der vorhandene Ban die WaveShield-ID.
     */
    fun saveAPIAntiCheatBan(event: AnticheatBanEvent, at: LocalDateTime = utcNow(), delayed: Boolean = false): Boolean {
        val correlationId = event.correlationId ?: return createNewAntiCheatBan(event, at, delayed)
        return try {
            val existingBan = getById(correlationId)
            existingBan.antiCheatId = event.banId
            save(existingBan)
            logger.info("Ban: ${event.banId} | Updated existing UserBan (correlationId: ${event.correlationId}) with antiCheatId")
            true
        } catch (e: Exception) {
            logger.error("Ban: ${event.banId} | Failed to update UserBan with correlationId: ${event.correlationId}", e)
            createNewAntiCheatBan(event, at, delayed)
        }
    }

    private fun createNewAntiCheatBan(event: AnticheatBanEvent, at: LocalDateTime, delayed: Boolean): Boolean {
        val idList = listOf(
            event.data.xbl?: "",
            event.data.live?: "",
            event.data.steam?: "",
            event.data.license?: "",
            "discord:${event.data.discord}"
        )
        val affectedUsers = fiveMUserService.findUsersByIds(idList, event.data.tokens?: emptyList())
        if (affectedUsers.isEmpty()) {
            logger.warn("Ban: ${event.banId} | No user found for anticheat ban (idList: $idList, discordId: ${event.data.discord})")
            return false
        }

        val fromUser = userService.checkAndGetSelfUser()
        val reason = "${event.data.reason ?: "N/A"}\n\n$ANTI_CHEAT_REASON_SUFFIX"

        saveEach(affectedUsers, event.banId, at, delayed) { affectedUser ->
            UserBan(
                affectedUser = affectedUser,
                fromUser = fromUser,
                reason = reason,
                timeStamp = at,
                antiCheatId = event.banId,
            )
        }
        return true
    }

    private fun saveEach(affectedUsers: Collection<User>, logId: String?, at: LocalDateTime, delayed: Boolean, ban: (User) -> UserBan) {
        affectedUsers.forEach { affectedUser ->
            val saved = save(ban(affectedUser))
            notificationService.sendUserPermBanned(saved, if (delayed) at else null)
            logger.info("Ban: $logId | Imported for user: ${affectedUser.username}")
        }
    }

    fun executeSecurityBan(user: User, reason: String, connectionId: Int): UserBan {
        val selfUser = userService.checkAndGetSelfUser()
        val savedBan = save(UserBan(
            affectedUser = user,
            fromUser = selfUser,
            reason = reason,
            securityBan = true
        ))

        val banId = savedBan.id!!
        val discordId = DiscordId.orNull(user.discordIdLong)
        afterCommit {
            fiveMApiService.postAntiCheatBan(
                source = connectionId.toString(),
                discordId = discordId,
                reason = "SECURITY BAN: $reason",
                correlationId = banId
            )
        }
        return savedBan
    }

    /** Auch eine aufgehobene Kopie zählt: derselbe Original-Ban wird nicht zweimal kopiert. */
    fun findCopiedBanForBan(affectedUser: User, originalBan: UserBan): UserBan? {
        return userBanRepository.findByAffectedUserAndCopiedFromBan(affectedUser, originalBan)
    }

    /** Ban-Evasion: Kopie für ein weiteres Konto, ohne WaveShield- und txAdmin-ID (die gehören dem Original). */
    fun copyBanForUser(originalBan: UserBan, targetUser: User): UserBan {
        val copiedBan = UserBan(
            affectedUser = targetUser,
            fromUser = originalBan.fromUser,
            reason = originalBan.reason,
            timeStamp = utcNow(),
            copiedFromBan = originalBan,
            antiCheatId = null,
            txAdminId = null,
        )
        val saved = save(copiedBan)
        notificationService.sendUserPermBanned(saved)
        return saved
    }

    fun hasActiveBan(user: User): Boolean {
        return userBanRepository.existsByAffectedUserAndRevokedFalse(user)
    }

    fun getActiveBan(user: User): UserBan? {
        return userBanRepository.findFirstByAffectedUserAndRevokedFalseOrderByTimeStampDesc(user)
    }

    fun getActiveBans(user: User): List<UserBan> {
        return userBanRepository.findByAffectedUserAndRevokedFalse(user)
    }

    fun hasActiveSecurityBan(user: User): Boolean {
        return userBanRepository.existsByAffectedUserAndSecurityBanTrueAndRevokedFalse(user)
    }

    /** Import-Bereich (`ImportWriter`): ein Ban aus einem anderen System, ohne Discord-Meldung und Kick. */
    fun createImported(sanction: ImportedSanction, txAdminId: String?, antiCheatId: String?): UserBan = save(UserBan(
        affectedUser = sanction.affected,
        fromUser = sanction.from,
        reason = sanction.reason,
        timeStamp = sanction.at,
        txAdminId = txAdminId,
        antiCheatId = antiCheatId,
        revoked = sanction.revocation != null,
        revokedDateTime = sanction.revocation?.at,
        revokedBy = sanction.revocation?.by,
        revokedReason = sanction.revocation?.reason,
    ))
}
