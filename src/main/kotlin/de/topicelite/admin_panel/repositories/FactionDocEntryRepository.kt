package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionDocEntry
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FactionDocEntryRepository : JpaRepository<FactionDocEntry, Long> {

    @Query(
        """
        SELECT DISTINCT e FROM FactionDocEntry e
        LEFT JOIN FETCH e.factions
        LEFT JOIN FETCH e.createdBy cb LEFT JOIN FETCH cb.user
        WHERE e.deleted = false
        ORDER BY e.entryDate DESC, e.id DESC
        """
    )
    fun findAllActiveWithFactions(): List<FactionDocEntry>

    /**
     * **`MEMBER OF`, NICHT `JOIN e.factions f WHERE f = :faction`.**
     * Ein Join in der WHERE-Klausel beschneidet dieselbe Collection, die per `JOIN FETCH`
     * geladen wird — der Eintrag käme dann nur noch mit der gefilterten Fraktion zurück und
     * die Chips in der UI würden die übrigen beteiligten Fraktionen verschlucken.
     */
    @Query(
        """
        SELECT DISTINCT e FROM FactionDocEntry e
        LEFT JOIN FETCH e.factions
        LEFT JOIN FETCH e.createdBy cb LEFT JOIN FETCH cb.user
        WHERE e.deleted = false AND :faction MEMBER OF e.factions
        ORDER BY e.entryDate DESC, e.id DESC
        """
    )
    fun findByFactionWithFactions(@Param("faction") faction: Faction): List<FactionDocEntry>

    @Query(
        """
        SELECT e FROM FactionDocEntry e
        LEFT JOIN FETCH e.factions
        WHERE e.id = :id AND e.deleted = false
        """
    )
    fun findActiveByIdWithFactions(@Param("id") id: Long): FactionDocEntry?
}
