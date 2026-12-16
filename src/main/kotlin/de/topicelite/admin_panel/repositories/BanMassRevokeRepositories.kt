package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.BanMassRevoke
import de.topicelite.admin_panel.entities.BanMassRevokeItem
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface BanMassRevokeRepository : JpaRepository<BanMassRevoke, Long> {
    fun findAllByOrderByCreatedAtDesc(pageable: Pageable): List<BanMassRevoke>
}

interface BanMassRevokeItemRepository : JpaRepository<BanMassRevokeItem, Long> {

    @Query("""
        SELECT i FROM BanMassRevokeItem i
        LEFT JOIN FETCH i.ban b
        LEFT JOIN FETCH b.affectedUser
        WHERE i.action.id = :actionId
        ORDER BY b.timeStamp, i.id
    """)
    fun findByActionIdFetched(@Param("actionId") actionId: Long): List<BanMassRevokeItem>

    /** Ban-IDs, die schon in einer Aktion stecken (für Nachzügler: nicht doppelt aufnehmen). */
    @Query("SELECT i.ban.id FROM BanMassRevokeItem i WHERE i.action.id = :actionId")
    fun findBanIdsByActionId(@Param("actionId") actionId: Long): List<Long>
}
