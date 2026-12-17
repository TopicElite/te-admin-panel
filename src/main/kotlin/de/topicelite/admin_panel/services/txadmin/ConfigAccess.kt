package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.TxAdminConfigFile
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.TxAdminConfigFileRepository
import net.dv8tion.jda.api.entities.Guild

/**
 * Who may see (and so edit) which config file: managers (`canManageTxAdminConfigs…` per server kind)
 * all of them, others through their tool group or a Discord role of the file (live from the bot's member
 * cache). Not a bean; [TxAdminConfigService] builds it.
 */
internal class ConfigAccess(
    private val fileRepository: TxAdminConfigFileRepository,
    private val discordGateway: DiscordGateway,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private data class Shares(val groupIds: Set<Long>, val roleIds: Set<Long>)
    @Volatile private var shares: Shares? = null

    fun canManage(webUser: WebUser, server: GameServer): Boolean =
        TxAdminRights.of(webUser.permissions, server.kind).manageConfigs

    fun canAccess(webUser: WebUser, file: TxAdminConfigFile, roles: Set<Long>? = null): Boolean {
        if (canManage(webUser, file.server)) return true
        val gid = webUser.toolPermissionGroup?.id
        if (gid != null && file.groups.any { it.id == gid }) return true
        if (file.discordRoleIds.isEmpty()) return false
        return (roles ?: roleIds(webUser)).any { it in file.discordRoleIds }
    }

    fun roleIds(webUser: WebUser): Set<Long> = try {
        guild.getMemberById(webUser.user.discordIdLong)?.roles?.map { it.idLong }?.toSet() ?: emptySet()
    } catch (e: Exception) {
        emptySet()
    }

    fun anyFileShared(webUser: WebUser, server: GameServer): Boolean {
        val roles = roleIds(webUser)
        return fileRepository.findAllByServerId(server.id!!).any { canAccess(webUser, it, roles) }
    }

    /** Runs on every page, so it reads a cache of all shares instead of the database. */
    fun navVisible(webUser: WebUser): Boolean {
        if (GameServerKind.entries.any { TxAdminRights.of(webUser.permissions, it).manageConfigs }) return true
        val s = shares()
        val gid = webUser.toolPermissionGroup?.id
        if (gid != null && gid in s.groupIds) return true
        return s.roleIds.isNotEmpty() && roleIds(webUser).any { it in s.roleIds }
    }

    /** Call after every change to the shares. */
    fun forgetShares() {
        shares = null
    }

    private fun shares(): Shares = shares ?: fileRepository.findAll().let { all ->
        Shares(all.flatMap { f -> f.groups.mapNotNull { it.id } }.toSet(), all.flatMap { it.discordRoleIds }.toSet())
    }.also { shares = it }

    /** Only roles that exist in the guild; a free ID from the form would otherwise be a silent share. */
    fun existingRoles(roleIds: List<Long>): MutableSet<Long> =
        roleIds.distinct().filter { guild.getRoleById(it) != null && it != guild.idLong }.toMutableSet()

    /** Role names for the list; without the bot the configs stay usable, only the names are missing. */
    fun roleMessages(ids: Set<Long>): List<UiMessage> {
        val connected = discordGateway.guild() ?: return ids.sorted().map { UiMessage("txadmin.config.role-unknown", it.toString()) }
        return ids.map { id ->
            connected.getRoleById(id)?.name?.let { it to UiMessage("txadmin.text", it) }
                ?: ("~$id" to UiMessage("txadmin.config.role-deleted", id.toString()))
        }.sortedBy { it.first }.map { it.second }
    }

    /** Role names for the action log (German, stored in `tx_admin_action_log`). */
    fun roleNames(ids: Set<Long>): List<String> {
        val connected = discordGateway.guild() ?: return ids.map { "Rolle $it" }.sorted()
        return ids.map { id -> connected.getRoleById(id)?.name ?: "Rolle $id (gelöscht)" }.sorted()
    }
}
