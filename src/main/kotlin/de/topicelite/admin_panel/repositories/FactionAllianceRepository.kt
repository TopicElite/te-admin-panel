package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionAlliance
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FactionAllianceRepository : JpaRepository<FactionAlliance, Long> {

    @Query(
        """
        SELECT a FROM FactionAlliance a
        LEFT JOIN FETCH a.factionA
        LEFT JOIN FETCH a.factionB
        LEFT JOIN FETCH a.createdBy cb LEFT JOIN FETCH cb.user
        ORDER BY a.status ASC, a.id DESC
        """
    )
    fun findAllWithFactions(): List<FactionAlliance>

    @Query(
        """
        SELECT a FROM FactionAlliance a
        LEFT JOIN FETCH a.factionA
        LEFT JOIN FETCH a.factionB
        LEFT JOIN FETCH a.createdBy cb LEFT JOIN FETCH cb.user
        WHERE a.factionA = :faction OR a.factionB = :faction
        ORDER BY a.status ASC, a.id DESC
        """
    )
    fun findByFaction(@Param("faction") faction: Faction): List<FactionAlliance>

    @Query(
        """
        SELECT a FROM FactionAlliance a
        LEFT JOIN FETCH a.factionA
        LEFT JOIN FETCH a.factionB
        WHERE a.id = :id
        """
    )
    fun findByIdWithFactions(@Param("id") id: Long): FactionAlliance?

    /**
     * Duplikat-Schutz: zwischen zwei Fraktionen darf nur ein *offenes* Bündnis existieren
     * (SUBMITTED oder ACTIVE). Beide Richtungen werden geprüft, weil der Service das Paar zwar
     * sortiert ablegt, Bestandsdaten aus einem Import das aber nicht garantieren.
     */
    @Query(
        """
        SELECT CASE WHEN COUNT(a) > 0 THEN true ELSE false END FROM FactionAlliance a
        WHERE a.status IN (de.topicelite.admin_panel.enums.AllianceStatus.SUBMITTED,
                           de.topicelite.admin_panel.enums.AllianceStatus.ACTIVE)
          AND ((a.factionA = :first AND a.factionB = :second)
            OR (a.factionA = :second AND a.factionB = :first))
        """
    )
    fun existsOpenBetween(@Param("first") first: Faction, @Param("second") second: Faction): Boolean
}
