package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserWhitelist
import de.topicelite.admin_panel.exceptions.UserWhitelistNotFoundException
import de.topicelite.admin_panel.repositories.UserWhitelistRepository
import de.topicelite.admin_panel.discord.services.RoleService
import de.topicelite.admin_panel.discord.enums.DiscordUserRoles
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class UserWhitelistService(
    private val userWhitelistRepository: UserWhitelistRepository,
    private val roleService: RoleService,
    private val userService: UserService,
) {

    fun save(userWhitelist: UserWhitelist): UserWhitelist {
        return userWhitelistRepository.save(userWhitelist)
    }

    fun getById(id: Long): UserWhitelist {
        return userWhitelistRepository.findById(id).orElseThrow { UserWhitelistNotFoundException() }
    }

    fun getAllByAffectedUser(affectedUser: User): MutableList<UserWhitelist> {
        val userWhitelist = userWhitelistRepository.findByAffectedUserOrderByTimeStampDesc(affectedUser)
        if (userWhitelist.isEmpty() && affectedUser.userRoles.contains(DiscordUserRoles.WHITELISTED)) {
            userWhitelist.add(
                save(UserWhitelist(
                        affectedUser = affectedUser,
                        fromUser = userService.checkAndGetSelfUser()?: User(),
                        timeStamp = utcNow()
                ))
            )
        }
        return userWhitelist
    }

    /** Aktuell gültige Whitelist, `null` = im Panel keine erfasst. */
    @Transactional(readOnly = true)
    fun findActive(affectedUser: User): UserWhitelist? =
        userWhitelistRepository.findByAffectedUserOrderByTimeStampDesc(affectedUser).firstOrNull { !it.revoked }

    fun getAllByFromUser(fromUser: User): MutableList<UserWhitelist> {
        return userWhitelistRepository.findByFromUserOrderByTimeStampDesc(fromUser)
    }

    /**
     * Erfasst die Whitelist und vergibt die Rolle, die „Whitelist vergeben“ (`IC_WHITELIST`) zugeordnet ist.
     * `null` = die Rolle ließ sich nicht vergeben, nichts erfasst. Eine bestehende Whitelist kommt unverändert zurück.
     */
    fun addWhitelistToAffectedUser(affectedUser: User, fromUser: User): UserWhitelist? {
        findActive(affectedUser)?.let { return it }
        val discordRoleAssignmentSuccess = roleService.addWhitelistRoleToUser(affectedUser.discordId)
        if (!discordRoleAssignmentSuccess) { return null }

        return userWhitelistRepository.save(
            UserWhitelist(
                affectedUser,
                fromUser
            )
        )
    }

    fun revokeWhitelistFromAffectedUser(affectedUser: User, revokedBy: User, whitelistId: Long, revokedReason: String): Boolean {
        val discordRoleAssignmentSuccess = roleService.removeWhitelistRoleToUser(affectedUser.discordId)
        if (!discordRoleAssignmentSuccess) { return false }
        return try {
            val whitelist = getById(whitelistId)
            whitelist.revokedBy = revokedBy
            whitelist.revoked = true
            whitelist.revokedDateTime = utcNow()
            whitelist.revokedReason = revokedReason

            save(whitelist)
            true
        } catch (e: UserWhitelistNotFoundException) {
            false
        }
    }

}