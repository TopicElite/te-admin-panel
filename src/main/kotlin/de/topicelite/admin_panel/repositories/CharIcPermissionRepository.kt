package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CharIcPermission
import de.topicelite.admin_panel.entities.User
import org.springframework.data.jpa.repository.JpaRepository

interface CharIcPermissionRepository : JpaRepository<CharIcPermission, Long> {
    fun findByUserOrderByCharIdAsc(user: User): List<CharIcPermission>
    fun findByUserAndCharId(user: User, charId: Int): CharIcPermission?
    fun findByCharIdentifier(charIdentifier: String): CharIcPermission?

    /** Alle Charaktere, die an dieser IC-Gruppe hängen — für den Live-Refresh nach Gruppenänderungen. */
    fun findByIcPermissionGroupId(groupId: Long): List<CharIcPermission>
}
