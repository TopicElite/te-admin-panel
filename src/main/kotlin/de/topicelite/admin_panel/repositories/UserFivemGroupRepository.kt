package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.FivemAceGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserFivemGroup
import org.springframework.data.jpa.repository.JpaRepository

interface UserFivemGroupRepository : JpaRepository<UserFivemGroup, Long> {
    fun findByUserOrderByAssignedAtDesc(user: User): List<UserFivemGroup>
    fun findByFivemGroup(fivemGroup: FivemAceGroup): List<UserFivemGroup>
    fun existsByUserAndFivemGroup(user: User, fivemGroup: FivemAceGroup): Boolean
    fun deleteByUserAndFivemGroup(user: User, fivemGroup: FivemAceGroup)
    fun deleteByFivemGroup(fivemGroup: FivemAceGroup)
}
