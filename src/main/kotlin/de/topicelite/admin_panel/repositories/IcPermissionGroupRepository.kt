package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.IcPermissionGroup
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface IcPermissionGroupRepository : JpaRepository<IcPermissionGroup, Long> {
    fun findByOrderByNameAsc(): List<IcPermissionGroup>
    fun existsByName(name: String): Boolean
}
