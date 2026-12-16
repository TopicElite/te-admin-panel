package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SecurityWhitelist
import de.topicelite.admin_panel.entities.User
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface SecurityWhitelistRepository : JpaRepository<SecurityWhitelist, Long> {

    fun findByUser(user: User): SecurityWhitelist?

    fun existsByUser(user: User): Boolean

    fun deleteByUser(user: User)

    @Query("""
        SELECT s FROM SecurityWhitelist s
        LEFT JOIN FETCH s.user
        LEFT JOIN FETCH s.whitelistedBy
        ORDER BY s.whitelistedAt DESC
    """,
    countQuery = "SELECT COUNT(s) FROM SecurityWhitelist s")
    fun findAllPaged(pageable: Pageable): Page<SecurityWhitelist>
}
