package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionMember
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FactionMemberRepository : JpaRepository<FactionMember, Long> {

    @Query(
        """
        SELECT m FROM FactionMember m
        LEFT JOIN FETCH m.addedBy ab LEFT JOIN FETCH ab.user
        WHERE m.faction = :faction
        ORDER BY m.characterName ASC
        """
    )
    fun findByFactionWithRelations(@Param("faction") faction: Faction): List<FactionMember>

    fun existsByFactionAndCharacterIdentifier(faction: Faction, characterIdentifier: String): Boolean

    /** A character can be listed in several factions → `List`, never `Optional`. */
    fun findByCharacterIdentifier(characterIdentifier: String): List<FactionMember>

    fun countByFaction(faction: Faction): Long

    /** Counts for the overview list, ONE query for all factions. */
    @Query("SELECT m.faction.id, COUNT(m) FROM FactionMember m GROUP BY m.faction.id")
    fun countGroupedByFaction(): List<Array<Any>>
}
