package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.i18n.UiMessage
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import org.springframework.stereotype.Service
import java.util.EnumSet

/** What a role is configured for; determines how strictly it is checked. */
enum class RolePurpose { AUTO_ROLE, VERIFICATION_GRANT, VERIFICATION_REMOVE, SELF_ROLE, REQUIRED, IGNORED }

/** What a channel is configured for. PANEL additionally needs message history (editing). */
enum class ChannelPurpose { PANEL, POST, LOG }

/** BLOCKED = never save/assign · ERROR = does not work like this · WARNING = works, but careful. */
enum class IssueLevel { BLOCKED, ERROR, WARNING }

/** A problem with a role; [message] is the text for the panel (language of the request). */
data class RoleIssue(val roleId: Long, val roleName: String, val level: IssueLevel, val message: UiMessage)

/**
 * **The single** place for role, channel and bot permission checks of the Discord community and
 * logs: selects (`DiscordGuildOptionsService.roles`), saving in the panel, the publisher and the
 * click handlers all use it. Reads only the JDA cache, so it is safe on the event thread.
 */
@Service
class DiscordRoleCheckService(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    /** Checks all [roleIds] for [purpose]; IDs of 0 are skipped. */
    fun checkRoles(roleIds: Collection<Long>, purpose: RolePurpose): List<RoleIssue> =
        roleIds.distinct().filter { it != 0L }.flatMap { id ->
            val role = guild.getRoleById(id)
            if (role == null) {
                val level = if (purpose.isAssign()) IssueLevel.ERROR else IssueLevel.WARNING
                listOf(RoleIssue(id, id.toString(), level, UiMessage("discord-admin.role-issue.missing")))
            } else {
                checkRole(role, purpose)
            }
        }

    /**
     * Checks an existing role. Required/exempt roles (REQUIRED, IGNORED) have nothing to object to;
     * all assigning purposes follow the rules below (order = importance, the first message serves
     * as the hint in selects).
     */
    fun checkRole(role: Role, purpose: RolePurpose): List<RoleIssue> {
        if (!purpose.isAssign()) return emptyList()
        fun issue(level: IssueLevel, message: UiMessage) = RoleIssue(role.idLong, role.name, level, message)

        if (role.isPublicRole) return listOf(issue(IssueLevel.BLOCKED, UiMessage("discord-admin.role-issue.everyone")))

        val issues = mutableListOf<RoleIssue>()
        if (role.isManaged) issues += issue(IssueLevel.BLOCKED, UiMessage("discord-admin.role-issue.managed"))
        if (hasDangerousPermissions(role)) issues += issue(IssueLevel.BLOCKED, UiMessage("discord-admin.role-issue.dangerous"))
        if (isTeamRole(role.idLong)) issues += issue(IssueLevel.BLOCKED, UiMessage("discord-admin.role-issue.team"))
        if (!guild.selfMember.canInteract(role)) {
            issues += issue(IssueLevel.ERROR, UiMessage("discord-admin.role-issue.above-bot"))
        }
        return issues
    }

    fun hasBlocking(issues: List<RoleIssue>): Boolean = issues.any { it.level == IssueLevel.BLOCKED }

    /** Error texts for a channel (language of the request); empty = all fine. */
    fun checkChannel(channelId: Long, purpose: ChannelPurpose): List<UiMessage> {
        if (channelId == 0L) return listOf(UiMessage("discord-admin.channel-issue.none"))
        val channel = guild.getGuildChannelById(channelId) ?: return listOf(UiMessage("discord-admin.channel-issue.missing"))
        if (channel !is GuildMessageChannel) return listOf(UiMessage("discord-admin.channel-issue.not-text", channel.name))

        val needed = buildList {
            add(Permission.VIEW_CHANNEL)
            add(Permission.MESSAGE_SEND)
            if (purpose == ChannelPurpose.PANEL) add(Permission.MESSAGE_HISTORY)
        }
        val self = guild.selfMember
        return needed.filterNot { self.hasPermission(channel, it) }
            .map { UiMessage("discord-admin.channel-issue.permission", channel.name, permissionLabel(it)) }
    }

    /**
     * Server-wide bot permissions. "Manage Roles" always; "View Audit Log" for all logs with an
     * actor; "Manage Server" for invite tracking.
     */
    fun botIssues(needAuditLog: Boolean, needInvites: Boolean): List<UiMessage> {
        val self = guild.selfMember
        return buildList {
            if (!self.hasPermission(Permission.MANAGE_ROLES)) {
                add(UiMessage("discord-admin.bot-issue.manage-roles"))
            }
            if (needAuditLog && !self.hasPermission(Permission.VIEW_AUDIT_LOGS)) {
                add(UiMessage("discord-admin.bot-issue.audit-log"))
            }
            if (needInvites && !self.hasPermission(Permission.MANAGE_SERVER)) {
                add(UiMessage("discord-admin.bot-issue.manage-server"))
            }
        }
    }

    /** Runtime check before every assign/remove: never call the API with an unsuitable role. */
    fun canAssign(role: Role): Boolean {
        val self = guild.selfMember
        return !role.isPublicRole &&
            !role.isManaged &&
            self.canInteract(role) &&
            self.hasPermission(Permission.MANAGE_ROLES) &&
            !hasDangerousPermissions(role) &&
            !isTeamRole(role.idLong)
    }

    private fun RolePurpose.isAssign(): Boolean = this in ASSIGN_PURPOSES

    private fun hasDangerousPermissions(role: Role): Boolean = role.permissions.any { it in DANGEROUS_PERMISSIONS }

    private fun isTeamRole(roleId: Long): Boolean =
        discordBindingService.isTeam(listOf(roleId))

    private fun permissionLabel(permission: Permission): Any = when (permission) {
        Permission.VIEW_CHANNEL -> UiMessage("discord-admin.permission.view-channel")
        Permission.MESSAGE_SEND -> UiMessage("discord-admin.permission.send-messages")
        Permission.MESSAGE_HISTORY -> UiMessage("discord-admin.permission.read-history")
        else -> permission.getName()
    }

    companion object {
        private val ASSIGN_PURPOSES = EnumSet.of(
            RolePurpose.AUTO_ROLE, RolePurpose.VERIFICATION_GRANT, RolePurpose.VERIFICATION_REMOVE, RolePurpose.SELF_ROLE,
        )

        /** A role with any of these permissions may never be assigned via button/auto-role. */
        val DANGEROUS_PERMISSIONS: Set<Permission> = EnumSet.of(
            Permission.ADMINISTRATOR,
            Permission.MANAGE_SERVER,
            Permission.MANAGE_ROLES,
            Permission.MANAGE_CHANNEL,
            Permission.MANAGE_PERMISSIONS,
            Permission.BAN_MEMBERS,
            Permission.KICK_MEMBERS,
            Permission.MODERATE_MEMBERS,
            Permission.MANAGE_WEBHOOKS,
            Permission.MESSAGE_MANAGE,
            Permission.MESSAGE_MENTION_EVERYONE,
            Permission.VIEW_AUDIT_LOGS,
        )
    }
}
