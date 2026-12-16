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

/** Wofür eine Rolle konfiguriert ist — bestimmt, wie streng geprüft wird. */
enum class RolePurpose { AUTO_ROLE, VERIFICATION_GRANT, VERIFICATION_REMOVE, SELF_ROLE, REQUIRED, IGNORED }

/** Wofür ein Kanal konfiguriert ist. PANEL braucht zusätzlich den Nachrichtenverlauf (Bearbeiten). */
enum class ChannelPurpose { PANEL, POST, LOG }

/** BLOCKED = nie speichern/vergeben · ERROR = funktioniert so nicht · WARNING = geht, aber Vorsicht. */
enum class IssueLevel { BLOCKED, ERROR, WARNING }

/** Ein Problem mit einer Rolle; [message] ist der Text fürs Panel (Sprache der Anfrage). */
data class RoleIssue(val roleId: Long, val roleName: String, val level: IssueLevel, val message: UiMessage)

/**
 * **Die eine** Stelle für Rollen-, Kanal- und Bot-Rechte-Prüfungen der Discord-Community und
 * -Logs: Auswahllisten (`DiscordGuildOptionsService.roles`), Speichern im Panel, Publisher und
 * Klick-Handler nutzen sie alle. Liest nur JDA-Cache — auch auf dem Event-Thread unbedenklich.
 */
@Service
class DiscordRoleCheckService(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    /** Prüft alle [roleIds] für [purpose]; IDs 0 werden übersprungen. */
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
     * Prüft eine vorhandene Rolle. Für Pflicht-/Ausnahme-Rollen (REQUIRED, IGNORED) gibt es nichts
     * zu beanstanden; für alle vergebenden Zwecke gelten die Regeln unten (Reihenfolge = Wichtigkeit,
     * die erste Meldung dient in Auswahllisten als Hinweis).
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

    /** Fehlertexte für einen Kanal (Sprache der Anfrage); leer = alles in Ordnung. */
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
     * Server-weite Bot-Rechte. „Rollen verwalten" immer; „Audit-Log anzeigen" für alle Logs mit
     * Auslöser; „Server verwalten" für das Einladungs-Tracking.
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

    /** Laufzeit-Prüfung vor jedem Vergeben/Entziehen — nie die API mit einer ungeeigneten Rolle rufen. */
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

        /** Wer eine dieser Rechte hat, darf nie per Button/Auto-Rolle vergeben werden. */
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
