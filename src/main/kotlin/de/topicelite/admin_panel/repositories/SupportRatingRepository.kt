package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.enums.SupportRatingResolution
import de.topicelite.admin_panel.enums.SupportRatingSource
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/** Average and count over a set of ratings. `average` is `null` if there are none. */
interface SupportRatingStats {
    val average: Double?
    val total: Long
}

/** Answers from the form of a rating, the basis of the "Problem solved?"/keyword evaluation. */
interface SupportRatingDetails {
    val resolution: SupportRatingResolution?
    val tags: String?
}

interface SupportRatingRepository : JpaRepository<SupportRating, Long> {

    fun existsByChannelIdLongAndPlayerDiscordIdLong(channelIdLong: Long, playerDiscordIdLong: Long): Boolean

    /** All requests whose thread still exists, the scheduler's work list. */
    fun findByThreadClosedAtIsNullAndThreadIdLongIsNotNull(): List<SupportRating>

    /**
     * Submitted ratings, newest first. All filters are required parameters with a neutral value
     * (`starsMin = 1`, `starsMax = 5`, `anySupporter = true` …) instead of `null`, so it stays ONE query
     * without `:param is null` constructs.
     */
    @Query(
        """
        select r from SupportRating r
        where r.deleted = false and r.stars is not null
          and r.stars >= :starsMin and r.stars <= :starsMax
          and r.createdAt >= :from and r.createdAt < :to
          and (:withComment = false or (r.comment is not null and r.comment <> ''))
          and (:anySource = true or r.source = :source)
          and (:anySupporter = true or exists (
                select 1 from SupportRatingSupporter s
                where s.rating = r and s.supporterDiscordIdLong = :supporter))
        order by r.createdAt desc
        """,
        countQuery = """
        select count(r) from SupportRating r
        where r.deleted = false and r.stars is not null
          and r.stars >= :starsMin and r.stars <= :starsMax
          and r.createdAt >= :from and r.createdAt < :to
          and (:withComment = false or (r.comment is not null and r.comment <> ''))
          and (:anySource = true or r.source = :source)
          and (:anySupporter = true or exists (
                select 1 from SupportRatingSupporter s
                where s.rating = r and s.supporterDiscordIdLong = :supporter))
        """
    )
    fun search(
        @Param("starsMin") starsMin: Int,
        @Param("starsMax") starsMax: Int,
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
        @Param("withComment") withComment: Boolean,
        @Param("anySource") anySource: Boolean,
        @Param("source") source: SupportRatingSource,
        @Param("anySupporter") anySupporter: Boolean,
        @Param("supporter") supporter: Long,
        pageable: Pageable,
    ): Page<SupportRating>

    /** Average and count for the same filters as [search]. */
    @Query(
        """
        select avg(r.stars) as average, count(r) as total from SupportRating r
        where r.deleted = false and r.stars is not null
          and r.stars >= :starsMin and r.stars <= :starsMax
          and r.createdAt >= :from and r.createdAt < :to
          and (:withComment = false or (r.comment is not null and r.comment <> ''))
          and (:anySource = true or r.source = :source)
          and (:anySupporter = true or exists (
                select 1 from SupportRatingSupporter s
                where s.rating = r and s.supporterDiscordIdLong = :supporter))
        """
    )
    fun stats(
        @Param("starsMin") starsMin: Int,
        @Param("starsMax") starsMax: Int,
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
        @Param("withComment") withComment: Boolean,
        @Param("anySource") anySource: Boolean,
        @Param("source") source: SupportRatingSource,
        @Param("anySupporter") anySupporter: Boolean,
        @Param("supporter") supporter: Long,
    ): SupportRatingStats

    /**
     * "Problem solved?" and keywords for the same filters as [search], only ratings whose form was
     * submitted. Counted in the service (keywords are comma-separated in one column).
     */
    @Query(
        """
        select r.resolution as resolution, r.tags as tags from SupportRating r
        where r.deleted = false and r.stars is not null and r.resolution is not null
          and r.stars >= :starsMin and r.stars <= :starsMax
          and r.createdAt >= :from and r.createdAt < :to
          and (:withComment = false or (r.comment is not null and r.comment <> ''))
          and (:anySource = true or r.source = :source)
          and (:anySupporter = true or exists (
                select 1 from SupportRatingSupporter s
                where s.rating = r and s.supporterDiscordIdLong = :supporter))
        """
    )
    fun details(
        @Param("starsMin") starsMin: Int,
        @Param("starsMax") starsMax: Int,
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
        @Param("withComment") withComment: Boolean,
        @Param("anySource") anySource: Boolean,
        @Param("source") source: SupportRatingSource,
        @Param("anySupporter") anySupporter: Boolean,
        @Param("supporter") supporter: Long,
    ): List<SupportRatingDetails>

    /** All requests in the period, the denominator of the response rate. */
    fun countByDeletedFalseAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(from: LocalDateTime, to: LocalDateTime): Long

    /** Of those the rated ones, the numerator of the response rate. */
    fun countByDeletedFalseAndStarsIsNotNullAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(from: LocalDateTime, to: LocalDateTime): Long
}
