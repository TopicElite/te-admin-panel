package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.models.DiscordMemberDto
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.models.toDto
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.discord.listeners.JdaReadyCallback
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.UserSnowflake
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@BelongsToModule("users")
@Service
class RoleService(
    private val userService: UserService,
    private val webUserService: WebUserService,
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
) : JdaReadyCallback {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = LoggerFactory.getLogger(RoleService::class.java)

    /** Start-up sync of users and team flags, every time the bot (re)connects. */
    override fun onJdaReady() = checkAllUsersAndRoles()

    fun checkAllUsersAndRoles() {
        logger.info("Checking for users and roles and add to Database")
        val members = loadMembers()
        members.forEach { member ->
            userService.initCheckUserByMemberDto(member)
        }
        teamMemberIds(members)?.let { ids ->
            webUserService.syncWebUserActiveFlags(ids)
            webUserService.blockFormerTeamMembers(ids)
        }
        logger.info("All users and roles have been checked and added to the database ({} members, {} bots skipped)",
            members.size, members.count { it.bot })
    }

    /**
     * Reads the mirrored roles of every member again after a binding changed. Never blocks accounts:
     * a wrong choice on the settings page must stay correctable.
     */
    fun resyncAfterBindingChange(purposes: Set<RoleBindingPurpose>) {
        val members = loadMembers()
        if (purposes.any { it != RoleBindingPurpose.TEAM }) members.forEach(userService::refreshUserRoles)
        if (RoleBindingPurpose.TEAM in purposes) teamMemberIds(members)?.let(webUserService::syncWebUserActiveFlags)
        logger.info("Roles synced after binding change: {}", purposes)
    }

    private fun loadMembers(): List<DiscordMemberDto> = guild.loadMembers().get().map { it.toDto() }

    /**
     * Discord IDs of the team; `null` = unknown (no binding or nobody has the role), then nobody loses access.
     * Bots never count, even with a team role.
     */
    private fun teamMemberIds(members: List<DiscordMemberDto>): Set<Long>? {
        val ids = members.filter { !it.bot && discordBindingService.isTeam(it.roles) }.map { it.idLong }.toSet()
        if (ids.isEmpty()) logger.warn("No member has a team role, panel account sync skipped")
        return ids.ifEmpty { null }
    }

    fun addWhitelistRoleToUser(discordId: DiscordId): Boolean {
        // An instance that does not send only maintains its DB; the sending instance assigns the role
        if (!discordGateway.sendsToDiscord()) {
            logger.info("Whitelist role for {} not granted: this instance does not send to Discord", discordId.value)
            return true
        }
        if (!discordBindingService.isBound(RoleBindingPurpose.IC_WHITELIST)) return true
        val role = discordBindingService.guildRole(RoleBindingPurpose.IC_WHITELIST) ?: return false
        return try {
            guild.addRoleToMember(UserSnowflake.fromId(discordId.value), role).complete()
            true
        } catch (e: Exception) {
            logger.warn("Could not add whitelist role for user {}: {}", discordId.value, e.message)
            false
        }
    }

    fun removeWhitelistRoleToUser(discordId: DiscordId): Boolean {
        if (!discordGateway.sendsToDiscord()) {
            logger.info("Whitelist role for {} not removed: this instance does not send to Discord", discordId.value)
            return true
        }
        if (!discordBindingService.isBound(RoleBindingPurpose.IC_WHITELIST)) return true
        val role = discordBindingService.guildRole(RoleBindingPurpose.IC_WHITELIST) ?: return false
        return try {
            guild.removeRoleFromMember(UserSnowflake.fromId(discordId.value), role).complete()
            true
        } catch (e: Exception) {
            logger.warn("Could not remove whitelist role for user {}: {}", discordId.value, e.message)
            false
        }
    }
}
