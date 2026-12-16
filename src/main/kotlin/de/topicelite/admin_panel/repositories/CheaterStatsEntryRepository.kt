package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsEntry
import de.topicelite.admin_panel.entities.User
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface CheaterStatsEntryRepository : JpaRepository<CheaterStatsEntry, Long> {

    fun findByUser(user: User): List<CheaterStatsEntry>

    fun findByUserOrderByDetectedAtDesc(user: User): List<CheaterStatsEntry>

    fun findByUserAndServerId(user: User, serverId: String): CheaterStatsEntry?

    fun existsByUser(user: User): Boolean

    fun countByUser(user: User): Long

    @Query("""
        SELECT DISTINCT c.user FROM CheaterStatsEntry c
        ORDER BY c.detectedAt DESC
    """)
    fun findAllUsersWithEntries(pageable: Pageable): Page<User>

    @Query("""
        SELECT c FROM CheaterStatsEntry c
        LEFT JOIN FETCH c.user
        ORDER BY c.detectedAt DESC
    """,
    countQuery = "SELECT COUNT(c) FROM CheaterStatsEntry c")
    fun findAllPaged(pageable: Pageable): Page<CheaterStatsEntry>

    fun deleteByUser(user: User)
}
