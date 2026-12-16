package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FactionRepository : JpaRepository<Faction, Long> {

    fun existsByNameIgnoreCase(name: String): Boolean

    /** Für die Duplikat-Prüfung beim Umbenennen — die eigene Zeile darf nicht mitzählen. */
    fun existsByNameIgnoreCaseAndIdNot(name: String, id: Long): Boolean

    /**
     * Bewusst `List`, nicht `Optional`: mehrere Fraktionen dürfen denselben Job tragen
     * (z. B. PD und State Police in einer Übergangsphase) — ein `Optional` würde hier mit
     * `NonUniqueResultException` fliegen.
     */
    fun findByJobName(jobName: String): List<Faction>

    @Query(
        """
        SELECT DISTINCT f FROM Faction f
        LEFT JOIN FETCH f.createdBy cb LEFT JOIN FETCH cb.user
        LEFT JOIN FETCH f.dissolvedBy db LEFT JOIN FETCH db.user
        ORDER BY f.name ASC
        """
    )
    fun findAllWithRelations(): List<Faction>

    @Query(
        """
        SELECT f FROM Faction f
        LEFT JOIN FETCH f.createdBy cb LEFT JOIN FETCH cb.user
        LEFT JOIN FETCH f.dissolvedBy db LEFT JOIN FETCH db.user
        WHERE f.id = :id
        """
    )
    fun findByIdWithRelations(@Param("id") id: Long): Faction?
}
