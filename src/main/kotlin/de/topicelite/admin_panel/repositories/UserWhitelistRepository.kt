package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserWhitelist
import org.springframework.data.repository.CrudRepository

interface UserWhitelistRepository: CrudRepository<UserWhitelist, Long> {

    fun findByAffectedUserOrderByTimeStampDesc(affectedUser: User): MutableList<UserWhitelist>

    fun findByFromUserOrderByTimeStampDesc(fromUser: User): MutableList<UserWhitelist>

}