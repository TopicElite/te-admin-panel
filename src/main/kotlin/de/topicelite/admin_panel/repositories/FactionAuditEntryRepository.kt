package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionAuditEntry
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FactionAuditEntryRepository : JpaRepository<FactionAuditEntry, Long> {

    /** Neueste zuerst — der Verlauf wird von oben gelesen. */
    @Query(
        """
        SELECT a FROM FactionAuditEntry a
        LEFT JOIN FETCH a.changedBy
        WHERE a.faction = :faction
        ORDER BY a.changedAt DESC, a.id DESC
        """
    )
    fun findByFactionWithUser(@Param("faction") faction: Faction): List<FactionAuditEntry>
}
