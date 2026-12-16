package de.topicelite.admin_panel.services.settings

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
     * Speichert und zieht die Mitglieder live nach. Ohne den Refresh sperrt der Negativ-Cache von
     * te_staff ein Mitglied, das zwischenzeitlich kein IC-Recht hatte, fünf Minuten aus.
     */
    fun save(group: IcPermissionGroup): IcPermissionGroup {
        val saved = groupRepository.save(group)
        refreshGroupMembers(saved.id)
        return saved
    }

    /**
     * IC-Refresh an alle Mitglieder (Teammitglieder und Charaktere) auf einem eigenen Thread, damit ein
     * hängender FiveM-Server das Speichern nicht blockiert. Die Discord-IDs werden vorher in der
     * Transaktion gesammelt, im Thread ist die JPA-Session zu.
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

    /** Gruppe als Basis, individuelle Rechte per Oder dazu. */
    fun computeEffectivePermissions(webUser: WebUser): IcPermissions {
        val effective = IcPermissions()
        webUser.icPermissionGroup?.applyTo(effective)
        webUser.icPermissions?.let { IcPermissionFlags.orInto(effective, it, IcPermissionFlags.ALL) }
        return effective
    }

    fun isDutyRequired(webUser: WebUser): Boolean {
        if (webUser.icPermissions?.dutyExempt == true) return false
        return webUser.icPermissionGroup?.dutyRequired ?: false
    }

    fun hasAnyIcPermission(webUser: WebUser): Boolean =
        IcPermissionFlags.hasAnyRight(computeEffectivePermissions(webUser))

    fun refreshOnlinePlayer(discordId: DiscordId) {
        try {
            fiveMApiService.postIcRefresh(discordId)
        } catch (_: Exception) {
            // Spieler offline oder Server nicht erreichbar: kein Fehler
        }
    }

    /**
     * Schiebt die Design-Wahl ans IC-Menü, nur wenn der Nutzer es überhaupt öffnen kann. Eigener
     * Daemon-Thread statt `@Async` (das Projekt hat kein `@EnableAsync`); offline verpufft der Aufruf,
     * das Menü liest die Werte beim nächsten Öffnen.
     */
    fun pushDesignToOnlinePlayer(webUser: WebUser, theme: String, corners: String, accent: String) {
        if (!hasAnyIcPermission(webUser)) return
        val discordId = DiscordId.orNull(webUser.user.discordIdLong) ?: return
        thread(isDaemon = true, name = "design-push-$discordId") {
            runCatching { fiveMApiService.postDesignUpdate(discordId, theme, corners, accent) }
        }
    }
}
