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
 * Wer welche Config-Datei sehen (= bearbeiten) darf: Verwalter (`canManageTxAdminConfigs…` je
 * Server-Art) alles, sonst die eigene Tool-Gruppe oder eine Discord-Rolle der Datei (live aus dem
 * Member-Cache des Bots). Kein Bean, der [TxAdminConfigService] baut ihn.
 */
internal class ConfigAccess(
    private val fileRepository: TxAdminConfigFileRepository,
    private val discordGateway: DiscordGateway,
) {
    /** Wirft `DiscordUnavailableException`, solange der Bot nicht verbunden ist. */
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

    /** Läuft auf jeder Seite, deshalb nur gegen einen Zwischenspeicher aller Freigaben, kein DB-Zugriff je Seite. */
    fun navVisible(webUser: WebUser): Boolean {
        if (GameServerKind.entries.any { TxAdminRights.of(webUser.permissions, it).manageConfigs }) return true
        val s = shares()
        val gid = webUser.toolPermissionGroup?.id
        if (gid != null && gid in s.groupIds) return true
        return s.roleIds.isNotEmpty() && roleIds(webUser).any { it in s.roleIds }
    }

    /** Nach jeder Änderung an Freigaben. */
    fun forgetShares() {
        shares = null
    }

    private fun shares(): Shares = shares ?: fileRepository.findAll().let { all ->
        Shares(all.flatMap { f -> f.groups.mapNotNull { it.id } }.toSet(), all.flatMap { it.discordRoleIds }.toSet())
    }.also { shares = it }

    /** Nur Rollen, die es in der Guild gibt — eine freie ID aus dem Formular wäre sonst eine stille Freigabe. */
    fun existingRoles(roleIds: List<Long>): MutableSet<Long> =
        roleIds.distinct().filter { guild.getRoleById(it) != null && it != guild.idLong }.toMutableSet()

    /** Rollennamen für die Liste; ohne Bot bleiben die Configs nutzbar, nur die Namen fehlen. */
    fun roleMessages(ids: Set<Long>): List<UiMessage> {
        val connected = discordGateway.guild() ?: return ids.sorted().map { UiMessage("txadmin.config.role-unknown", it.toString()) }
        return ids.map { id ->
            connected.getRoleById(id)?.name?.let { it to UiMessage("txadmin.text", it) }
                ?: ("~$id" to UiMessage("txadmin.config.role-deleted", id.toString()))
        }.sortedBy { it.first }.map { it.second }
    }

    /** Rollennamen fürs Protokoll (deutsch, gespeichert in `tx_admin_action_log`). */
    fun roleNames(ids: Set<Long>): List<String> {
        val connected = discordGateway.guild() ?: return ids.map { "Rolle $it" }.sorted()
        return ids.map { id -> connected.getRoleById(id)?.name ?: "Rolle $id (gelöscht)" }.sorted()
    }
}
