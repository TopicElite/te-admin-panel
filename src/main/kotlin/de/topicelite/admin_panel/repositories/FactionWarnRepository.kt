package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionWarn
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface FactionWarnRepository : JpaRepository<FactionWarn, Long> {

    /**
     * **Ascending**: the basis of the running warn number ("2nd faction warn"). The number is not stored but
     * computed in `FactionWarnService.getWarns()` from the position in this list; the display reverses it afterwards.
     */
    @Query(
        """
        SELECT w FROM FactionWarn w
        LEFT JOIN FETCH w.issuedBy ib LEFT JOIN FETCH ib.user
        LEFT JOIN FETCH w.revokedBy rb LEFT JOIN FETCH rb.user
        WHERE w.faction = :faction
        ORDER BY w.issuedAt ASC, w.id ASC
        """
    )
    fun findByFactionOrderByIssuedAtAsc(@Param("faction") faction: Faction): List<FactionWarn>

    /**
     * Active = not revoked AND not expired yet. `:now` is passed in instead of using `CURRENT_TIMESTAMP`:
     * the app stores UTC throughout, independent of the database server's clock. Same pattern as
     * `UserTempBanRepository.findActiveTempBans`.
     */
    @Query(
        """
        SELECT w FROM FactionWarn w
        WHERE w.faction = :faction AND w.revoked = false AND w.expiresAt > :now
        ORDER BY w.expiresAt ASC
        """
    )
    fun findActiveWarns(@Param("faction") faction: Faction, @Param("now") now: LocalDateTime): List<FactionWarn>

    /** Counts for the overview list, ONE query for all factions instead of one per row. */
    @Query(
        """
        SELECT w.faction.id, COUNT(w) FROM FactionWarn w
        WHERE w.revoked = false AND w.expiresAt > :now
        GROUP BY w.faction.id
        """
    )
    fun countActiveGroupedByFaction(@Param("now") now: LocalDateTime): List<Array<Any>>

    /** Total of counting (= not revoked) warns per faction, expired ones included. */
    @Query(
        """
        SELECT w.faction.id, COUNT(w) FROM FactionWarn w
        WHERE w.revoked = false
        GROUP BY w.faction.id
        """
    )
    fun countTotalGroupedByFaction(): List<Array<Any>>

    @Query(
        """
        SELECT w FROM FactionWarn w
        LEFT JOIN FETCH w.faction
        LEFT JOIN FETCH w.issuedBy ib LEFT JOIN FETCH ib.user
        ORDER BY w.issuedAt DESC, w.id DESC
        """
    )
    fun findAllWithRelations(): List<FactionWarn>

    @Query(
        """
        SELECT w FROM FactionWarn w
        LEFT JOIN FETCH w.faction
        LEFT JOIN FETCH w.issuedBy ib LEFT JOIN FETCH ib.user
        WHERE w.id = :id
        """
    )
    fun findByIdWithRelations(@Param("id") id: Long): FactionWarn?
}
