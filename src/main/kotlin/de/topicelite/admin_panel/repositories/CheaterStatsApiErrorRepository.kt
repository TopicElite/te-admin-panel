package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsApiError
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface CheaterStatsApiErrorRepository : JpaRepository<CheaterStatsApiError, Long> {

    /**
     * The open row for an error pattern within the dedup window.
     *
     * `httpStatus` is `null` on timeouts, hence `(:httpStatus IS NULL AND e.httpStatus IS NULL)` instead of
     * `=`: `= NULL` never matches in SQL and would create a new row for every timeout, the very flood the
     * grouping is meant to prevent.
     */
    @Query(
        """
        SELECT e FROM CheaterStatsApiError e
         WHERE e.endpoint = :endpoint
           AND e.errorType = :errorType
           AND (e.httpStatus = :httpStatus OR (:httpStatus IS NULL AND e.httpStatus IS NULL))
           AND e.lastOccurredAt >= :since
         ORDER BY e.lastOccurredAt DESC
         LIMIT 1
        """
    )
    fun findOpenBucket(
        @Param("endpoint") endpoint: CheaterStatsEndpoint,
        @Param("errorType") errorType: CheaterStatsErrorType,
        @Param("httpStatus") httpStatus: Int?,
        @Param("since") since: LocalDateTime,
    ): CheaterStatsApiError?

    /**
     * Increments an existing error without loading it first.
     *
     * Deliberately an UPDATE, not read-modify-write: the counter runs in the connect path, and two concurrent
     * connects would otherwise overwrite each other.
     */
    @Modifying
    @Query(
        """
        UPDATE CheaterStatsApiError e
           SET e.occurrenceCount = e.occurrenceCount + 1,
               e.lastOccurredAt = :now,
               e.message = :message,
               e.responseBody = :responseBody
         WHERE e.id = :id
        """
    )
    fun bumpOccurrence(
        @Param("id") id: Long,
        @Param("now") now: LocalDateTime,
        @Param("message") message: String,
        @Param("responseBody") responseBody: String?,
    ): Int

    @Query(
        value = "SELECT e FROM CheaterStatsApiError e LEFT JOIN FETCH e.triggeredBy LEFT JOIN FETCH e.acknowledgedBy",
        countQuery = "SELECT COUNT(e) FROM CheaterStatsApiError e",
    )
    fun findAllPaged(pageable: Pageable): Page<CheaterStatsApiError>

    /** For the warning badge in the navigation and on the config page. */
    fun countByAcknowledgedAtIsNull(): Long

    fun deleteByLastOccurredAtBefore(cutoff: LocalDateTime): Long
}
