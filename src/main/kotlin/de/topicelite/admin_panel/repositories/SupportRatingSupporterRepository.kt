package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.entities.SupportRatingSupporter
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/** Ø und Anzahl der Bewertungen eines Teamlers. */
interface SupporterRatingAggregate {
    val discordId: Long
    val average: Double
    val total: Long
}

/** Wie oft ein Teamler eine bestimmte Sternezahl bekommen hat. */
interface SupporterStarCount {
    val stars: Int
    val total: Long
}

interface SupportRatingSupporterRepository : JpaRepository<SupportRatingSupporter, Long> {

    fun existsByRating(rating: SupportRating): Boolean

    fun findByRatingIn(ratings: Collection<SupportRating>): List<SupportRatingSupporter>

    /** EINE Sammel-Query für den ganzen Team-Bestand, Zeitraum `[from, to)` nach Support-Zeitpunkt. */
    @Query(
        """
        select s.supporterDiscordIdLong as discordId, avg(r.stars) as average, count(r) as total
        from SupportRatingSupporter s join s.rating r
        where r.deleted = false and r.stars is not null
          and r.createdAt >= :from and r.createdAt < :to
        group by s.supporterDiscordIdLong
        """
    )
    fun aggregateBySupporter(
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
    ): List<SupporterRatingAggregate>

    /** Verteilung 1–5 über alle Bewertungen eines Teamlers. */
    @Query(
        """
        select r.stars as stars, count(r) as total
        from SupportRatingSupporter s join s.rating r
        where r.deleted = false and r.stars is not null
          and s.supporterDiscordIdLong = :supporter
        group by r.stars
        """
    )
    fun starDistribution(@Param("supporter") supporter: Long): List<SupporterStarCount>
}
