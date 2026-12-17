package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CharIcPermission
import de.topicelite.admin_panel.entities.User
import org.springframework.data.jpa.repository.JpaRepository

interface CharIcPermissionRepository : JpaRepository<CharIcPermission, Long> {
    fun findByUserOrderByCharIdAsc(user: User): List<CharIcPermission>
    fun findByUserAndCharId(user: User, charId: Int): CharIcPermission?
    fun findByCharIdentifier(charIdentifier: String): CharIcPermission?

    /** All characters attached to this IC group, for the live refresh after group changes. */
    fun findByIcPermissionGroupId(groupId: Long): List<CharIcPermission>
}
