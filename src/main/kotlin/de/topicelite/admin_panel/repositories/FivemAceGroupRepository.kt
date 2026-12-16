package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.FivemAceGroup
import org.springframework.data.jpa.repository.JpaRepository

interface FivemAceGroupRepository : JpaRepository<FivemAceGroup, Long> {
    fun findByOrderBySortOrderAscNameAsc(): List<FivemAceGroup>
    fun findByName(name: String): FivemAceGroup?
    fun existsByName(name: String): Boolean
    fun findByParentName(parentName: String): List<FivemAceGroup>
}
