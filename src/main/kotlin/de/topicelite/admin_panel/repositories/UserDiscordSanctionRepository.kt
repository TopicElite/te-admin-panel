package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserDiscordSanction
import de.topicelite.admin_panel.enums.DiscordSanctionType
import org.springframework.data.jpa.repository.JpaRepository

interface UserDiscordSanctionRepository : JpaRepository<UserDiscordSanction, Long> {

    fun findByAffectedUserOrderByTimeStampDesc(affectedUser: User): MutableList<UserDiscordSanction>

    fun findByAffectedUserAndTypeAndRevokedFalse(affectedUser: User, type: DiscordSanctionType): List<UserDiscordSanction>

    fun findByTypeAndRevokedFalse(type: DiscordSanctionType): List<UserDiscordSanction>
}
