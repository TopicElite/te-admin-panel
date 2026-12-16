package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CharFivemGroup
import de.topicelite.admin_panel.entities.FivemAceGroup
import de.topicelite.admin_panel.entities.User
import org.springframework.data.jpa.repository.JpaRepository

interface CharFivemGroupRepository : JpaRepository<CharFivemGroup, Long> {
    fun findByUserOrderByCharIdAscAssignedAtDesc(user: User): List<CharFivemGroup>
    fun findByUserAndCharId(user: User, charId: Int): List<CharFivemGroup>
    fun findByUserAndCharIdAndFivemGroup(user: User, charId: Int, fivemGroup: FivemAceGroup): CharFivemGroup?
    fun findByCharIdentifier(charIdentifier: String): List<CharFivemGroup>
    fun findByFivemGroup(fivemGroup: FivemAceGroup): List<CharFivemGroup>
    fun deleteByFivemGroup(fivemGroup: FivemAceGroup)
}
