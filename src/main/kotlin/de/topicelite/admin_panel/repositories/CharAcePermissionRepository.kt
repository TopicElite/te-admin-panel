package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CharAcePermission
import de.topicelite.admin_panel.entities.User
import org.springframework.data.jpa.repository.JpaRepository

interface CharAcePermissionRepository : JpaRepository<CharAcePermission, Long> {
    fun findByUserOrderByCharIdAscCreatedAtDesc(user: User): List<CharAcePermission>
    fun findByUserAndCharId(user: User, charId: Int): List<CharAcePermission>
    fun findByUserAndCharIdAndAceAndValue(user: User, charId: Int, ace: String, value: String): CharAcePermission?
    fun findByCharIdentifier(charIdentifier: String): List<CharAcePermission>
}
