package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.AcePermissionTemplate
import org.springframework.data.jpa.repository.JpaRepository

interface AcePermissionTemplateRepository : JpaRepository<AcePermissionTemplate, Long> {
    fun findByOrderByNameAsc(): List<AcePermissionTemplate>
}
