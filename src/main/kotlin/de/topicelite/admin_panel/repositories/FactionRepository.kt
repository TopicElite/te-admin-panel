package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FactionRepository : JpaRepository<Faction, Long> {

    fun existsByNameIgnoreCase(name: String): Boolean

    /** For the duplicate check on rename; the own row must not count. */
    fun existsByNameIgnoreCaseAndIdNot(name: String, id: Long): Boolean

    /**
     * Deliberately `List`, not `Optional`: several factions may carry the same job (e.g. PD and State Police
     * during a transition); an `Optional` would throw `NonUniqueResultException` here.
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
