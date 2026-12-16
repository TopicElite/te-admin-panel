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

/** Ø und Anzahl über eine Menge von Bewertungen. `average` ist `null`, wenn es keine gibt. */
interface SupportRatingStats {
    val average: Double?
    val total: Long
}

/** Antworten aus dem Bewertungs-Formular einer Bewertung — Grundlage der Auswertung „Problem gelöst?"/Stichworte. */
interface SupportRatingDetails {
    val resolution: SupportRatingResolution?
    val tags: String?
}

interface SupportRatingRepository : JpaRepository<SupportRating, Long> {

    fun existsByChannelIdLongAndPlayerDiscordIdLong(channelIdLong: Long, playerDiscordIdLong: Long): Boolean

    /** Alle Anfragen, deren Thread noch existiert — Arbeitsliste des Schedulers. */
    fun findByThreadClosedAtIsNullAndThreadIdLongIsNotNull(): List<SupportRating>

    /**
     * Abgegebene Bewertungen, neueste zuerst. Alle Filter sind Pflichtparameter mit neutralem
     * Wert (`starsMin = 1`, `starsMax = 5`, `anySupporter = true` …) statt `null` — so bleibt es
     * bei EINER Query ohne `:param is null`-Konstrukte.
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

    /** Ø und Anzahl zu denselben Filtern wie [search]. */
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
     * „Problem gelöst?" und Stichworte zu denselben Filtern wie [search] — nur Bewertungen, deren
     * Formular abgeschickt wurde. Gezählt wird im Service (Stichworte stehen kommagetrennt in einer Spalte).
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

    /** Alle Anfragen im Zeitraum — Nenner der Antwortquote. */
    fun countByDeletedFalseAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(from: LocalDateTime, to: LocalDateTime): Long

    /** Davon bewertet — Zähler der Antwortquote. */
    fun countByDeletedFalseAndStarsIsNotNullAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(from: LocalDateTime, to: LocalDateTime): Long
}
