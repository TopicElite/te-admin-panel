package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ToolPermissionGroup
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface ToolPermissionGroupRepository : JpaRepository<ToolPermissionGroup, Long> {
    fun findByOrderByNameAsc(): List<ToolPermissionGroup>
    fun existsByName(name: String): Boolean
}
