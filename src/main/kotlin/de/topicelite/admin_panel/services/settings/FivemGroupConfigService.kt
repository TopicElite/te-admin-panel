package de.topicelite.admin_panel.services.settings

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
     * Die **eine** Stelle, die bestimmt, von wem eine Gruppe erbt (`inheritsFrom` beim Start und Live-Sync):
     * [FivemAceGroup.parentName], sonst die Standard-Gruppe. Die Standard-Gruppe selbst erbt von niemandem.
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
     * [sortOrder] entscheidet bei mehreren Zuweisungen über die ESX-Primärgruppe (niedriger gewinnt).
     * Es gibt immer genau eine Standard-Gruppe: wird [isDefault] gesetzt, verliert die bisherige es.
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

        val saved = groupRepository.save(
            group.copy(displayName = displayName.trim(), sortOrder = sortOrder, isDefault = isDefault, parentName = normParent)
        )
        return GroupUpdate(saved, oldEffectiveParent, effectiveParentOf(saved, defaultGroupName()))
    }

    private fun clearDefaultExcept(id: Long) {
        groupRepository.findByOrderBySortOrderAscNameAsc()
            .filter { it.isDefault && it.id != id }
            .forEach { groupRepository.save(it.copy(isDefault = false)) }
    }

    /** Fallback für Spieler ohne Zuweisung und Anker der ACE-Vererbung. */
    fun getDefaultGroup(): FivemAceGroup? =
        groupRepository.findByOrderBySortOrderAscNameAsc().firstOrNull { it.isDefault }

    fun defaultGroupName(): String = getDefaultGroup()?.name ?: FALLBACK_GROUP

    /**
     * Jeder Endpunkt, aus dem te_staff Principals ableitet, muss die Standard-Gruppe mitliefern:
     * te_staff setzt die Principals per Diff, sonst entfernt der eine Endpunkt, was der andere gesetzt hat.
     */
    fun withDefaultGroup(groups: List<String>): List<String> =
        (groups + defaultGroupName()).distinct()

    /**
     * Löscht die Gruppe samt Zuweisungen; die müssen zuerst weg, sonst bricht der Fremdschlüssel auf
     * `config_fivem_groups` das Löschen ab. Kind-Gruppen erben danach wieder von der Standard-Gruppe.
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
     * Läuft über die Gruppen, nicht über die ACE-Zeilen: Auch eine Gruppe ohne ACE muss in der Antwort
     * stehen, sonst setzt te_staff für sie weder Vererbung noch Marker-ACE und sie bleibt unsichtbar.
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
     * Wie [getAllGroupsWithAces], dazu Priorität, Vererbung und je Gruppe der Marker-ACE: FiveM kann
     * Principals nicht auflisten, Zugehörigkeit lässt sich nur per `IsPlayerAceAllowed` prüfen.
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

    /** ESX-Primärgruppe: niedrigster sortOrder, bei Gleichstand der erste Name; unbekannte Namen zählen nicht. */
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

        /** Rückfall ohne Standard-Gruppe, entspricht dem ESX-Default. */
        const val FALLBACK_GROUP = "user"

        /** Marker-ACE, mit dem te_staff und ESX die Zugehörigkeit zu group.<name> prüfen können. */
        fun markerAce(groupName: String): String = "esx.group.$groupName"
    }
}
