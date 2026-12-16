package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.dataimport.ImportedSanction
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserWarn
import de.topicelite.admin_panel.exceptions.UserWarnNotFoundException
import de.topicelite.admin_panel.repositories.UserWarnRepository
import de.topicelite.admin_panel.services.security.SanctionRateLimiter
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class UserWarnService(
    private val userWarnRepository: UserWarnRepository,
    private val notificationService: NotificationService,
    private val rateLimiter: SanctionRateLimiter,
) {

    fun getAll(): List<UserWarn> {
        return userWarnRepository.findAll().toList()
    }

    fun getAllByAffectedUser(affectedUser: User): MutableList<UserWarn> {
        return userWarnRepository.findByAffectedUserOrderByTimeStampDesc(affectedUser)
    }

    fun getAllByFromUser(fromUser: User): MutableList<UserWarn> {
        return userWarnRepository.findByFromUserOrderByTimeStampDesc(fromUser)
    }

    fun save(userWarn: UserWarn): UserWarn {
        return userWarnRepository.save(userWarn)
    }

    fun executeWarn(affectedUser: User, fromUser: User, reason: String, verbal: Boolean): UserWarn {
        rateLimiter.checkAndRecord(fromUser.id!!)
        val userWarn = save(UserWarn(affectedUser, fromUser, reason, verbal))
        notificationService.sendUserWarned(userWarn)
        return userWarn
    }

    fun getById(id: Long): UserWarn {
        return userWarnRepository.findById(id).orElseThrow { UserWarnNotFoundException() }
    }

    fun getByTxAdminId(txAdminID: String): MutableList<UserWarn> {
        return userWarnRepository.findByTxAdminId(txAdminID)
    }

    /** Import-Bereich (`ImportWriter`): eine Verwarnung aus einem anderen System, ohne Discord-Meldung. */
    fun createImported(sanction: ImportedSanction, txAdminId: String?): UserWarn = save(UserWarn(
        affectedUser = sanction.affected,
        fromUser = sanction.from,
        reason = sanction.reason,
        timeStamp = sanction.at,
        txAdminId = txAdminId.orEmpty(),
        revoked = sanction.revocation != null,
        revokedDateTime = sanction.revocation?.at,
        revokedBy = sanction.revocation?.by,
        revokedReason = sanction.revocation?.reason,
    ))

    fun revokeWarn(id: Long, revokedBy: User, reason: String): Boolean {
        return try {
            val warn = getById(id)
            warn.revoked = true
            warn.revokedDateTime = utcNow()
            warn.revokedBy = revokedBy
            warn.revokedReason = reason

            save(warn)
            true
        } catch (e: UserWarnNotFoundException) {
            false
        }
    }

}