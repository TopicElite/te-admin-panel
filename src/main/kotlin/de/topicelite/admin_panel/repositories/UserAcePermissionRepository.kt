package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserAcePermission
import org.springframework.data.jpa.repository.JpaRepository

interface UserAcePermissionRepository : JpaRepository<UserAcePermission, Long> {
    fun findByUserOrderByCreatedAtDesc(user: User): List<UserAcePermission>
}
