package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.GrafanaLogGroup
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface GrafanaLogGroupRepository : JpaRepository<GrafanaLogGroup, Long> {
    fun findByOrderByNameAsc(): List<GrafanaLogGroup>
    fun existsByNameIgnoreCase(name: String): Boolean
    fun findFirstByOrgId(orgId: Long): GrafanaLogGroup?
}
