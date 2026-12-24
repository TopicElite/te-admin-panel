package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserFivemGroup
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.FivemAceGroupRepository
import de.topicelite.admin_panel.repositories.UserFivemGroupRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class UserFivemGroupService(
    private val repository: UserFivemGroupRepository,
    private val groupRepository: FivemAceGroupRepository,
) {
    fun getAll(): List<UserFivemGroup> = repository.findAll()

    fun getGroupsForUser(user: User): List<UserFivemGroup> =
        repository.findByUserOrderByAssignedAtDesc(user)

    fun assignGroup(user: User, groupId: Long, assignedBy: WebUser?): UserFivemGroup {
        val group = groupRepository.findById(groupId).orElseThrow { IllegalArgumentException("Gruppe nicht gefunden") }
        if (repository.existsByUserAndFivemGroup(user, group)) {
            throw IllegalArgumentException("Benutzer hat die Gruppe '${group.displayName}' bereits")
        }
        return repository.save(UserFivemGroup(user = user, fivemGroup = group, assignedBy = assignedBy))
    }

    @Transactional
    fun removeGroup(user: User, groupId: Long): String? {
        val group = groupRepository.findById(groupId).orElse(null) ?: return null
        repository.deleteByUserAndFivemGroup(user, group)
        return group.name
    }

    /** Names of the user's FiveM groups that apply on [server] (`null` = all of them); the default group applies everywhere. */
    fun getGroupNamesForUser(user: User, server: GameServer? = null): List<String> =
        repository.findByUserOrderByAssignedAtDesc(user)
            .filter { it.fivemGroup.isDefault || it.fivemGroup.appliesOn(server) }
            .map { it.fivemGroup.name }
}
