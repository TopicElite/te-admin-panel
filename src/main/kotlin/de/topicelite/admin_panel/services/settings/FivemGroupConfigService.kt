package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.ServerScope
import de.topicelite.admin_panel.entities.FivemAceGroup
import de.topicelite.admin_panel.entities.FivemGroupAce
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.CharFivemGroupRepository
import de.topicelite.admin_panel.repositories.FivemAceGroupRepository
import de.topicelite.admin_panel.repositories.FivemGroupAceRepository
import de.topicelite.admin_panel.repositories.UserFivemGroupRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class FivemGroupConfigService(
    private val groupRepository: FivemAceGroupRepository,
    private val aceRepository: FivemGroupAceRepository,
    private val userFivemGroupRepository: UserFivemGroupRepository,
    private val charFivemGroupRepository: CharFivemGroupRepository,
) {

    fun getAllGroups(): List<FivemAceGroup> =
        groupRepository.findByOrderBySortOrderAscNameAsc()

    fun getGroupById(id: Long): FivemAceGroup? =
        groupRepository.findById(id).orElse(null)

    fun createGroup(name: String, displayName: String, parentName: String? = null): FivemAceGroup {
        if (name.isBlank()) throw PermissionGroupRejected(UiMessage("team.group.name-empty"))
        val normalized = name.lowercase().trim()
        if (!normalized.matches(GROUP_NAME_PATTERN)) throw PermissionGroupRejected(UiMessage("team.fivem-group.error.name-pattern"))
        if (groupRepository.existsByName(normalized)) throw PermissionGroupRejected(UiMessage("team.group.exists", normalized))
        val normParent = normalizeParent(parentName, normalized)
        return groupRepository.save(FivemAceGroup(name = normalized, displayName = displayName.trim(), parentName = normParent))
    }

    private fun normalizeParent(parentName: String?, ownName: String): String? {
        val norm = parentName?.lowercase()?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (norm == ownName) throw PermissionGroupRejected(UiMessage("team.fivem-group.error.self-parent"))
        if (!groupRepository.existsByName(norm)) throw PermissionGroupRejected(UiMessage("team.fivem-group.error.no-parent", norm))
        return norm
    }

    /**
     * The **single** place deciding whom a group inherits from (`inheritsFrom` in startup and live sync):
     * [FivemAceGroup.parentName], otherwise the default group. The default group itself inherits from nobody.
     */
    private fun effectiveParentOf(group: FivemAceGroup, defaultName: String?): String? {
        if (group.isDefault) return null
        val resolved = group.parentName?.takeIf { it.isNotBlank() } ?: defaultName
        return resolved?.takeIf { it != group.name }
    }

    fun effectiveParentName(group: FivemAceGroup): String? = effectiveParentOf(group, defaultGroupName())

    private fun wouldCreateCycle(groupName: String, startParent: String): Boolean {
        val parentByName = groupRepository.findByOrderBySortOrderAscNameAsc().associate { it.name to it.parentName }
        var current: String? = startParent
        var guard = 0
        while (current != null) {
            if (current == groupName) return true
            if (guard++ > MAX_INHERITANCE_DEPTH) return true
            current = parentByName[current]?.takeIf { it.isNotBlank() }
        }
        return false
    }

    /**
     * With several assignments, [sortOrder] decides the ESX primary group (lower wins).
     * There is always exactly one default group: setting [isDefault] clears it on the previous one.
     */
    @Transactional
    fun updateGroup(id: Long, displayName: String, sortOrder: Int, isDefault: Boolean, parentName: String?): GroupUpdate {
        val group = groupRepository.findById(id).orElseThrow { IllegalArgumentException("Gruppe nicht gefunden") }
        if (displayName.isBlank()) throw PermissionGroupRejected(UiMessage("team.fivem-group.error.display-name-empty"))

        val normParent = normalizeParent(parentName, group.name)
        if (normParent != null && wouldCreateCycle(group.name, normParent)) {
            throw PermissionGroupRejected(UiMessage("team.fivem-group.error.cycle"))
        }
        val oldEffectiveParent = effectiveParentOf(group, defaultGroupName())

        if (isDefault && !group.isDefault) clearDefaultExcept(id)
        if (!isDefault && group.isDefault) throw PermissionGroupRejected(UiMessage("team.fivem-group.error.one-default"))

        val changed = group.copy(displayName = displayName.trim(), sortOrder = sortOrder, isDefault = isDefault, parentName = normParent)
        // The default group is every player's fallback and applies on every server
        if (changed.isDefault) changed.changeScope(ServerScope.ALL, emptyList())
        val saved = groupRepository.save(changed)
        return GroupUpdate(saved, oldEffectiveParent, effectiveParentOf(saved, defaultGroupName()))
    }

    /** Stores the server scope set on [group] (`ServerScoped.changeScope`); nothing else of the group changes. */
    @Transactional
    fun saveScope(group: FivemAceGroup): FivemAceGroup = groupRepository.save(group)

    private fun clearDefaultExcept(id: Long) {
        groupRepository.findByOrderBySortOrderAscNameAsc()
            .filter { it.isDefault && it.id != id }
            .forEach { groupRepository.save(it.copy(isDefault = false)) }
    }

    /** Fallback for players without an assignment and anchor of ACE inheritance. */
    fun getDefaultGroup(): FivemAceGroup? =
        groupRepository.findByOrderBySortOrderAscNameAsc().firstOrNull { it.isDefault }

    fun defaultGroupName(): String = getDefaultGroup()?.name ?: FALLBACK_GROUP

    /**
     * Every endpoint te_staff derives principals from must include the default group: te_staff applies
     * principals as a diff, otherwise one endpoint removes what the other set.
     */
    fun withDefaultGroup(groups: List<String>): List<String> =
        (groups + defaultGroupName()).distinct()

    /**
     * Deletes the group with its assignments; those go first, otherwise the foreign key on
     * `config_fivem_groups` aborts the delete. Child groups then inherit from the default group again.
     */
    @Transactional
    fun deleteGroup(id: Long): GroupDeletion {
        val group = groupRepository.findById(id).orElse(null) ?: return GroupDeletion(emptyList(), emptyList())
        if (group.isDefault) throw PermissionGroupRejected(UiMessage("team.fivem-group.error.delete-default"))

        val affected = (userFivemGroupRepository.findByFivemGroup(group).map { it.user } +
            charFivemGroupRepository.findByFivemGroup(group).map { it.user })
            .distinctBy { it.id }

        val children = groupRepository.findByParentName(group.name)
        children.forEach { child -> groupRepository.save(child.copy(parentName = null)) }

        userFivemGroupRepository.deleteByFivemGroup(group)
        charFivemGroupRepository.deleteByFivemGroup(group)
        aceRepository.deleteByGroup(group)
        groupRepository.delete(group)
        return GroupDeletion(affected, children.map { it.name })
    }

    fun getAcesForGroup(groupId: Long): List<FivemGroupAce> {
        val group = groupRepository.findById(groupId).orElse(null) ?: return emptyList()
        return aceRepository.findByGroupOrderByAceAsc(group)
    }

    fun addAce(groupId: Long, ace: String, value: String): FivemGroupAce {
        val group = groupRepository.findById(groupId).orElseThrow { PermissionGroupRejected(UiMessage("team.group.not-found")) }
        if (ace.isBlank()) throw PermissionGroupRejected(UiMessage("team.fivem-group.error.ace-empty"))
        if (value != "allow" && value != "deny") throw PermissionGroupRejected(UiMessage("team.fivem-group.error.value"))
        return aceRepository.save(FivemGroupAce(group = group, ace = ace.trim(), value = value))
    }

    fun removeAce(id: Long) = aceRepository.deleteById(id)

    /**
     * Iterates groups, not ACE rows: a group without ACEs must appear too, otherwise te_staff sets
     * neither inheritance nor marker ACE for it and it stays invisible.
     */
    fun getAllGroupsWithAces(): Map<String, List<FivemGroupAce>> {
        val acesByGroupId = aceRepository.findAllByOrderByGroupNameAscAceAsc().groupBy { it.group.id }
        return groupRepository.findByOrderBySortOrderAscNameAsc()
            .associate { group -> group.name to (acesByGroupId[group.id] ?: emptyList()) }
    }

    data class GroupSyncAce(val ace: String, val value: String)

    data class GroupSyncEntry(
        val name: String,
        val sortOrder: Int,
        val isDefault: Boolean,
        val inheritsFrom: String?,
        val aces: List<GroupSyncAce>,
    )

    /**
     * Like [getAllGroupsWithAces], plus priority, inheritance and a marker ACE per group: FiveM cannot
     * list principals, membership can only be checked via `IsPlayerAceAllowed`.
     */
    fun getGroupSyncPayload(): List<GroupSyncEntry> {
        val acesByGroupId = aceRepository.findAllByOrderByGroupNameAscAceAsc().groupBy { it.group.id }
        val groups = groupRepository.findByOrderBySortOrderAscNameAsc()
        val defaultGroup = groups.firstOrNull { it.isDefault }

        return groups.map { group ->
            val configured = (acesByGroupId[group.id] ?: emptyList()).map { GroupSyncAce(it.ace, it.value) }
            val marker = GroupSyncAce(markerAce(group.name), "allow")
            GroupSyncEntry(
                name = group.name,
                sortOrder = group.sortOrder,
                isDefault = group.isDefault,
                inheritsFrom = effectiveParentOf(group, defaultGroup?.name),
                aces = configured + marker,
            )
        }
    }

    /** ESX primary group: lowest sortOrder, on a tie the first name; unknown names do not count. */
    fun resolvePrimaryGroup(groupNames: List<String>): String {
        val known = groupRepository.findByOrderBySortOrderAscNameAsc()
        val fallback = known.firstOrNull { it.isDefault }?.name ?: FALLBACK_GROUP
        if (groupNames.isEmpty()) return fallback

        val assigned = groupNames.toSet()
        return known.firstOrNull { it.name in assigned }?.name ?: fallback
    }

    data class GroupUpdate(
        val group: FivemAceGroup,
        val oldEffectiveParent: String?,
        val newEffectiveParent: String?,
    )

    data class GroupDeletion(
        val affectedUsers: List<User>,
        val orphanedChildren: List<String>,
    )

    companion object {
        private val GROUP_NAME_PATTERN = Regex("^[a-z0-9_-]+$")
        private const val MAX_INHERITANCE_DEPTH = 100

        /** Fallback without a default group, matches the ESX default. */
        const val FALLBACK_GROUP = "user"

        /** Marker ACE that te_staff and ESX use to check membership in group.<name>. */
        fun markerAce(groupName: String): String = "esx.group.$groupName"
    }
}
