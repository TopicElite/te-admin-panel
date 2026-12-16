package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.enums.DiscordEventType
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleAddEvent
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleRemoveEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

@BelongsToModule("users")
@Component
class RoleUpdateListener(
    private val userService: UserService,
    private val webUserService: WebUserService,
    private val discordBindingService: DiscordBindingService,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(RoleUpdateListener::class.java)

    override fun onGuildMemberRoleAdd(event: GuildMemberRoleAddEvent) =
        handleRoles(event.member, event.roles, DiscordEventType.ADDED)

    override fun onGuildMemberRoleRemove(event: GuildMemberRoleRemoveEvent) =
        handleRoles(event.member, event.roles, DiscordEventType.REMOVED)

    private fun handleRoles(member: Member, roles: List<Role>, eventType: DiscordEventType) {
        // Bots and Discord's system account never become panel users, not even through a role
        if (member.user.isBot || member.user.isSystem) return
        roles.forEach { role ->
            // Bindings from Settings → Discord (read from memory, no DB access on the event thread)
            val playerRole = discordBindingService.userRoleFor(role.idLong) != null
            val teamRole = role.idLong in discordBindingService.roles(RoleBindingPurpose.TEAM)
            if (playerRole) {
                logger.info("Player role {}: userId={}, roleId={}", eventType, member.idLong, role.idLong)
                try {
                    userService.updateUserRoles(member.discordId, member.effectiveName, member.user.name, role.idLong, eventType)
                } catch (e: Exception) {
                    logger.error("Error in updateUserRoles for userId={}, roleId={}: {}", member.idLong, role.idLong, e.message, e)
                }
            }
            if (teamRole) {
                logger.info("Team role {}: userId={}, roleId={}", eventType, member.idLong, role.idLong)
                try {
                    webUserService.updateUserRoles(member.discordId, member.effectiveName, member.user.name, role.idLong, eventType)
                } catch (e: Exception) {
                    logger.error("Error in updateUserRoles (web) for userId={}, roleId={}: {}", member.idLong, role.idLong, e.message, e)
                }
            }
        }
    }
}
