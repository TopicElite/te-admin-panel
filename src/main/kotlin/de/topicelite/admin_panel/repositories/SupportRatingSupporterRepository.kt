package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.entities.SupportRatingSupporter
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/** Average and count of a team member's ratings. */
interface SupporterRatingAggregate {
    val discordId: Long
    val average: Double
    val total: Long
}

/** How often a team member got a given number of stars. */
interface SupporterStarCount {
    val stars: Int
    val total: Long
}

interface SupportRatingSupporterRepository : JpaRepository<SupportRatingSupporter, Long> {

    fun existsByRating(rating: SupportRating): Boolean

    fun findByRatingIn(ratings: Collection<SupportRating>): List<SupportRatingSupporter>

    /** ONE query for the whole team, period `[from, to)` by support time. */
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

    /** Distribution 1–5 over all ratings of a team member. */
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
