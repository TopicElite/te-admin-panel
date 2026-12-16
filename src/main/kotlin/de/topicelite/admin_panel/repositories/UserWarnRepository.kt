package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserWarn
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface UserWarnRepository: JpaRepository<UserWarn, Long> {

    fun findByAffectedUserOrderByTimeStampDesc(affectedUser: User): MutableList<UserWarn>

    fun findByFromUserOrderByTimeStampDesc(fromUser: User): MutableList<UserWarn>

    fun findByTxAdminId(txAdminId: String): MutableList<UserWarn>

    @Query("""
        SELECT w FROM UserWarn w
        LEFT JOIN FETCH w.affectedUser
        LEFT JOIN FETCH w.fromUser
        ORDER BY w.timeStamp DESC
    """,
    countQuery = "SELECT COUNT(w) FROM UserWarn w")
    fun findAllPaged(pageable: Pageable): Page<UserWarn>
}
