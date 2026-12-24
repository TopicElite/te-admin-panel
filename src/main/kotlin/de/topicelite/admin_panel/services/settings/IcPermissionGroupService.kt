package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.on
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.entities.IcPermissionGroup
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.CharIcPermissionRepository
import de.topicelite.admin_panel.repositories.IcPermissionGroupRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import kotlin.concurrent.thread

@Service
@Transactional
class IcPermissionGroupService(
    private val groupRepository: IcPermissionGroupRepository,
    private val webUserRepository: WebUserRepository,
    private val charIcPermissionRepository: CharIcPermissionRepository,
    private val fiveMApiService: FiveMApiService,
) {

    fun getAll(): List<IcPermissionGroup> = groupRepository.findByOrderByNameAsc()

    fun getById(id: Long): IcPermissionGroup? = groupRepository.findById(id).orElse(null)

    fun create(name: String, color: String): IcPermissionGroup {
        if (name.isBlank()) throw PermissionGroupRejected(UiMessage("team.group.name-empty"))
        if (groupRepository.existsByName(name.trim())) throw PermissionGroupRejected(UiMessage("team.group.exists", name.trim()))
        return groupRepository.save(IcPermissionGroup(name = name.trim(), color = color))
    }

    /**
     * Saves and refreshes the members live. Without the refresh, te_staff's negative cache locks out
     * a member who briefly had no IC right for five minutes.
     */
    fun save(group: IcPermissionGroup): IcPermissionGroup {
        val saved = groupRepository.save(group)
        refreshGroupMembers(saved.id)
        return saved
    }

    /**
     * IC refresh for all members (team members and characters) on a separate thread so a hanging
     * FiveM server does not block saving. Discord IDs are collected inside the transaction first;
     * the JPA session is closed in the thread.
     */
    fun refreshGroupMembers(groupId: Long?) {
        if (groupId == null) return
        val discordIds = (
            webUserRepository.findAllByIcPermissionGroupId(groupId).map { it.user.discordIdLong } +
            charIcPermissionRepository.findByIcPermissionGroupId(groupId).map { it.user.discordIdLong }
        ).distinct().mapNotNull { DiscordId.orNull(it) }
        if (discordIds.isEmpty()) return
        thread(isDaemon = true, name = "ic-group-refresh-$groupId") {
            discordIds.forEach { runCatching { fiveMApiService.postIcRefresh(it) } }
        }
    }

    /** Returns the number of members that lost the group. */
    fun delete(id: Long): Int {
        val affectedUsers = webUserRepository.findAllByIcPermissionGroupId(id)
        affectedUsers.forEach { user ->
            user.icPermissionGroup = null
            webUserRepository.save(user)
            DiscordId.orNull(user.user.discordIdLong)?.let { refreshOnlinePlayer(it) }
        }
        groupRepository.deleteById(id)
        return affectedUsers.size
    }

    /** Group as the base (when it applies on [server]), individual rights OR-ed on top. */
    fun computeEffectivePermissions(webUser: WebUser, server: GameServer? = null): IcPermissions {
        val effective = IcPermissions()
        webUser.icPermissionGroup.on(server)?.applyTo(effective)
        webUser.icPermissions?.let { IcPermissionFlags.orInto(effective, it, IcPermissionFlags.ALL) }
        return effective
    }

    fun isDutyRequired(webUser: WebUser, server: GameServer? = null): Boolean {
        if (webUser.icPermissions?.dutyExempt == true) return false
        return webUser.icPermissionGroup.on(server)?.dutyRequired ?: false
    }

    fun hasAnyIcPermission(webUser: WebUser, server: GameServer? = null): Boolean =
        IcPermissionFlags.hasAnyRight(computeEffectivePermissions(webUser, server))

    fun refreshOnlinePlayer(discordId: DiscordId) {
        try {
            fiveMApiService.postIcRefresh(discordId)
        } catch (_: Exception) {
            // Player offline or server unreachable: not an error.
        }
    }

    /**
     * Pushes the design choice to the IC menu, only if the user can open it at all. Own daemon thread
     * instead of `@Async` (no `@EnableAsync` in the project); offline the call is lost, and the menu
     * reads the values on next open.
     */
    fun pushDesignToOnlinePlayer(webUser: WebUser, theme: String, corners: String, accent: String) {
        if (!hasAnyIcPermission(webUser)) return
        val discordId = DiscordId.orNull(webUser.user.discordIdLong) ?: return
        thread(isDaemon = true, name = "design-push-$discordId") {
            runCatching { fiveMApiService.postDesignUpdate(discordId, theme, corners, accent) }
        }
    }
}
