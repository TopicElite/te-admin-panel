package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.FivemAceGroup
import de.topicelite.admin_panel.entities.FivemGroupAce
import org.springframework.data.jpa.repository.JpaRepository

interface FivemGroupAceRepository : JpaRepository<FivemGroupAce, Long> {
    fun findByGroupOrderByAceAsc(group: FivemAceGroup): List<FivemGroupAce>
    fun findAllByOrderByGroupNameAscAceAsc(): List<FivemGroupAce>
    fun deleteByGroup(group: FivemAceGroup)
}
