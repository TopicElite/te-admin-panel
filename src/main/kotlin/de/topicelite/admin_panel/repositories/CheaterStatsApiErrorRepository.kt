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
     * Die offene Zeile für ein Fehlerbild innerhalb des Dedup-Fensters.
     *
     * `httpStatus` ist bei Timeouts `null`, deshalb `(:httpStatus IS NULL AND e.httpStatus IS NULL)`
     * statt `=` — ein `= NULL` träfe in SQL nie zu und würde für jeden Timeout eine neue Zeile
     * anlegen, also genau die Zeilenflut erzeugen, die die Zusammenfassung verhindern soll.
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
     * Zählt einen bestehenden Fehler hoch, ohne ihn vorher zu laden.
     *
     * Bewusst als UPDATE und nicht als Lesen-Ändern-Speichern: der Zähler läuft im Connect-Pfad
     * und zwei gleichzeitige Connects würden sich sonst gegenseitig überschreiben.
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

    /** Für das Warn-Badge in der Navigation bzw. auf der Config-Seite. */
    fun countByAcknowledgedAtIsNull(): Long

    fun deleteByLastOccurredAtBefore(cutoff: LocalDateTime): Long
}
