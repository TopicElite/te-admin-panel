package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionAnnouncement
import de.topicelite.admin_panel.entities.FactionWarn
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface FactionAnnouncementRepository : JpaRepository<FactionAnnouncement, Long> {

    @Query(
        """
        SELECT n FROM FactionAnnouncement n
        LEFT JOIN FETCH n.faction
        LEFT JOIN FETCH n.createdBy cb LEFT JOIN FETCH cb.user
        ORDER BY n.publishedAt DESC, n.id DESC
        """
    )
    fun findAllWithRelations(): List<FactionAnnouncement>

    @Query(
        """
        SELECT n FROM FactionAnnouncement n
        LEFT JOIN FETCH n.faction
        LEFT JOIN FETCH n.createdBy cb LEFT JOIN FETCH cb.user
        WHERE n.faction = :faction
        ORDER BY n.publishedAt DESC, n.id DESC
        """
    )
    fun findByFactionWithRelations(@Param("faction") faction: Faction): List<FactionAnnouncement>

    /** Steuert den „bereits veröffentlicht"-Hinweis am Warn. */
    fun findFirstBySourceWarn(sourceWarn: FactionWarn): FactionAnnouncement?

    /** Alle Warn-ids, zu denen es schon eine Bekanntmachung gibt — eine Query statt je Warn eine. */
    @Query("SELECT n.sourceWarn.id FROM FactionAnnouncement n WHERE n.sourceWarn IS NOT NULL")
    fun findAnnouncedWarnIds(): List<Long>
}
