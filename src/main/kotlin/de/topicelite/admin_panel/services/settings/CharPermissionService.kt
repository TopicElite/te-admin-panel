package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.on
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.entities.CharAcePermission
import de.topicelite.admin_panel.entities.CharFivemGroup
import de.topicelite.admin_panel.entities.CharIcPermission
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.CharAcePermissionRepository
import de.topicelite.admin_panel.repositories.CharFivemGroupRepository
import de.topicelite.admin_panel.repositories.CharIcPermissionRepository
import de.topicelite.admin_panel.repositories.FivemAceGroupRepository
import de.topicelite.admin_panel.repositories.IcPermissionGroupRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CharPermissionService(
    private val charIcPermissionRepository: CharIcPermissionRepository,
    private val charFivemGroupRepository: CharFivemGroupRepository,
    private val charAcePermissionRepository: CharAcePermissionRepository,
    private val fivemAceGroupRepository: FivemAceGroupRepository,
    private val icPermissionGroupRepository: IcPermissionGroupRepository,
    private val webUserRepository: WebUserRepository,
    private val userFivemGroupService: UserFivemGroupService,
    private val userAcePermissionService: UserAcePermissionService,
    private val icPermissionGroupService: IcPermissionGroupService,
) {

    fun getIcPermissionsForUser(user: User): List<CharIcPermission> =
        charIcPermissionRepository.findByUserOrderByCharIdAsc(user)

    fun getIcPermissionForChar(user: User, charId: Int): CharIcPermission? =
        charIcPermissionRepository.findByUserAndCharId(user, charId)

    fun saveIcPermission(charIcPermission: CharIcPermission): CharIcPermission =
        charIcPermissionRepository.save(charIcPermission)

    fun deleteIcPermission(id: Long) = charIcPermissionRepository.deleteById(id)

    /** Group as the base (when it applies on [server]), the character's individual rights OR-ed on top. */
    fun computeEffectiveCharIcPermissions(charIcPermission: CharIcPermission, server: GameServer? = null): IcPermissions {
        val effective = IcPermissions()
        charIcPermission.icPermissionGroup.on(server)?.applyTo(effective)
        charIcPermission.icPermissions?.let { IcPermissionFlags.orInto(effective, it, IcPermissionFlags.ALL) }
        return effective
    }

    fun isCharDutyRequired(charIcPermission: CharIcPermission): Boolean {
        if (charIcPermission.icPermissions?.dutyExempt == true) return false
        return charIcPermission.icPermissionGroup?.dutyRequired ?: false
    }

    fun setCharIcGroup(user: User, charId: Int, charIdentifier: String, groupId: Long?, assignedBy: WebUser?): CharIcPermission {
        val group = if (groupId != null) icPermissionGroupRepository.findById(groupId).orElse(null) else null
        val existing = charIcPermissionRepository.findByUserAndCharId(user, charId)
        return if (existing != null) {
            existing.icPermissionGroup = group
            charIcPermissionRepository.save(existing)
        } else {
            charIcPermissionRepository.save(CharIcPermission(user = user, charId = charId, charIdentifier = charIdentifier, icPermissionGroup = group, assignedBy = assignedBy))
        }
    }

    fun updateCharIcPermissions(user: User, charId: Int, charIdentifier: String, newPerms: IcPermissions, assignedBy: WebUser?): CharIcPermission {
        val existing = charIcPermissionRepository.findByUserAndCharId(user, charId)
        return if (existing != null) {
            if (existing.icPermissions == null) existing.icPermissions = IcPermissions()
            existing.icPermissions!!.copyFrom(newPerms)
            charIcPermissionRepository.save(existing)
        } else {
            val perms = IcPermissions().also { it.copyFrom(newPerms) }
            charIcPermissionRepository.save(CharIcPermission(user = user, charId = charId, charIdentifier = charIdentifier, icPermissions = perms, assignedBy = assignedBy))
        }
    }

    fun getFivemGroupsForUser(user: User): List<CharFivemGroup> =
        charFivemGroupRepository.findByUserOrderByCharIdAscAssignedAtDesc(user)

    fun getFivemGroupsForChar(user: User, charId: Int): List<CharFivemGroup> =
        charFivemGroupRepository.findByUserAndCharId(user, charId)

    fun assignFivemGroup(user: User, charId: Int, charIdentifier: String, groupId: Long, assignedBy: WebUser?): CharFivemGroup {
        val group = fivemAceGroupRepository.findById(groupId).orElseThrow { IllegalArgumentException("Gruppe nicht gefunden") }
        if (charFivemGroupRepository.findByUserAndCharIdAndFivemGroup(user, charId, group) != null) {
            throw IllegalArgumentException("Charakter hat die Gruppe '${group.displayName}' bereits")
        }
        return charFivemGroupRepository.save(
            CharFivemGroup(user = user, charId = charId, charIdentifier = charIdentifier, fivemGroup = group, assignedBy = assignedBy)
        )
    }

    fun removeFivemGroup(id: Long): Boolean {
        if (!charFivemGroupRepository.existsById(id)) return false
        charFivemGroupRepository.deleteById(id)
        return true
    }

    fun getAcePermissionsForUser(user: User): List<CharAcePermission> =
        charAcePermissionRepository.findByUserOrderByCharIdAscCreatedAtDesc(user)

    fun getAcePermissionsForChar(user: User, charId: Int): List<CharAcePermission> =
        charAcePermissionRepository.findByUserAndCharId(user, charId)

    fun addAcePermission(
        user: User,
        charId: Int,
        charIdentifier: String,
        ace: String,
        value: String,
        comment: String?,
        createdBy: WebUser?,
    ): CharAcePermission {
        require(ace.isNotBlank()) { "ACE darf nicht leer sein" }
        require(value == "allow" || value == "deny") { "Wert muss 'allow' oder 'deny' sein" }
        return charAcePermissionRepository.save(
            CharAcePermission(
                user = user,
                charId = charId,
                charIdentifier = charIdentifier,
                ace = ace.trim(),
                value = value,
                comment = comment?.trim()?.ifBlank { null },
                createdBy = createdBy,
            )
        )
    }

    fun removeAcePermission(id: Long): Boolean {
        if (!charAcePermissionRepository.existsById(id)) return false
        charAcePermissionRepository.deleteById(id)
        return true
    }

    data class AceEntry(val ace: String, val value: String)

    data class CharConfigDto(
        val groups: List<String>,
        val aces: List<AceEntry>,
        val icGroupName: String?,
        val icGroupColor: String?,
        val icPermissions: Map<String, Boolean>,
        val dutyRequired: Boolean,
    )

    /**
     * All rights of a character ([charIdentifier], e.g. `char1:abc123`) for te_staff when the
     * character loads: the team member's global rights and the character's, OR-ed or merged.
     * `null` if nothing is assigned to the character itself. Groups that do not apply on [server] are left out.
     */
    fun getCharConfig(charIdentifier: String, server: GameServer? = null): CharConfigDto? {
        val icPerm = charIcPermissionRepository.findByCharIdentifier(charIdentifier)
        val fivemGroups = charFivemGroupRepository.findByCharIdentifier(charIdentifier)
        val acePerms = charAcePermissionRepository.findByCharIdentifier(charIdentifier)
        if (icPerm == null && fivemGroups.isEmpty() && acePerms.isEmpty()) return null

        val user = icPerm?.user ?: fivemGroups.firstOrNull()?.user ?: acePerms.firstOrNull()?.user
        val webUser = user?.let { webUserRepository.findByUser(it).orElse(null) }
        val charGroup = icPerm?.icPermissionGroup.on(server)
        val memberGroup = webUser?.icPermissionGroup.on(server)
        return CharConfigDto(
            groups = combinedGroups(user, fivemGroups, server),
            aces = combinedAces(user, acePerms),
            icGroupName = charGroup?.name ?: memberGroup?.name,
            icGroupColor = charGroup?.color ?: memberGroup?.color,
            icPermissions = IcPermissionFlags.apiMap(combinedIcPermissions(webUser, icPerm, server)),
            dutyRequired = combinedDutyRequired(webUser, icPerm, server),
        )
    }

    private fun combinedIcPermissions(webUser: WebUser?, icPerm: CharIcPermission?, server: GameServer?): IcPermissions {
        val combined = IcPermissions()
        if (webUser != null) IcPermissionFlags.orInto(combined, icPermissionGroupService.computeEffectivePermissions(webUser, server), IcPermissionFlags.ALL)
        if (icPerm != null) IcPermissionFlags.orInto(combined, computeEffectiveCharIcPermissions(icPerm, server), IcPermissionFlags.ALL)
        return combined
    }

    /** Required if either group requires it, unless the exemption applies globally or on the character. */
    private fun combinedDutyRequired(webUser: WebUser?, icPerm: CharIcPermission?, server: GameServer?): Boolean {
        val exempt = icPerm?.icPermissions?.dutyExempt == true || webUser?.icPermissions?.dutyExempt == true
        val charRequires = icPerm?.icPermissionGroup.on(server)?.dutyRequired ?: false
        val globalRequires = webUser?.let { icPermissionGroupService.isDutyRequired(it, server) } ?: false
        return !exempt && (charRequires || globalRequires)
    }

    private fun combinedGroups(user: User?, charGroups: List<CharFivemGroup>, server: GameServer?): List<String> {
        val global = user?.let { userFivemGroupService.getGroupNamesForUser(it, server) } ?: emptyList()
        val own = charGroups.map { it.fivemGroup }.filter { it.isDefault || it.appliesOn(server) }.map { it.name }
        return (global + own).distinct()
    }

    private fun combinedAces(user: User?, charAces: List<CharAcePermission>): List<AceEntry> {
        val global = user?.let { userAcePermissionService.getAcesForUser(it).map { a -> AceEntry(a.ace, a.value) } } ?: emptyList()
        return (global + charAces.map { AceEntry(it.ace, it.value) }).distinctBy { "${it.ace}|${it.value}" }
    }

    /** All character numbers of the user that carry any right, sorted. */
    fun getKnownCharIds(user: User): List<Int> {
        val fromIc = charIcPermissionRepository.findByUserOrderByCharIdAsc(user).map { it.charId }
        val fromGroups = charFivemGroupRepository.findByUserOrderByCharIdAscAssignedAtDesc(user).map { it.charId }
        val fromAces = charAcePermissionRepository.findByUserOrderByCharIdAscCreatedAtDesc(user).map { it.charId }
        return (fromIc + fromGroups + fromAces).distinct().sorted()
    }
}
