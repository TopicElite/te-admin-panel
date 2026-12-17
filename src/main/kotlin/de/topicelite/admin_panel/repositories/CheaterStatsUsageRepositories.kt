package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsKeyStatus
import de.topicelite.admin_panel.entities.CheaterStatsUsageDaily
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface CheaterStatsUsageDailyRepository : JpaRepository<CheaterStatsUsageDaily, Long> {

    /**
     * Atomic increment. **No** read-modify-write: the counter runs in the connect path, and two concurrent
     * connects would otherwise overwrite each other, on a number that reflects token spending of all things.
     *
     * Returns the number of changed rows; `0` means the row does not exist yet and the service creates it.
     */
    @Modifying
    @Query(
        """
        UPDATE CheaterStatsUsageDaily u
           SET u.callCount = u.callCount + 1,
               u.tokenCost = u.tokenCost + :cost,
               u.errorCount = u.errorCount + :errorDelta
         WHERE u.usageDate = :date AND u.endpoint = :endpoint AND u.source = :source
        """
    )
    fun increment(
        @Param("date") date: LocalDate,
        @Param("endpoint") endpoint: CheaterStatsEndpoint,
        @Param("source") source: String,
        @Param("cost") cost: Int,
        @Param("errorDelta") errorDelta: Int,
    ): Int

    fun findByUsageDateBetweenOrderByUsageDateDesc(from: LocalDate, to: LocalDate): List<CheaterStatsUsageDaily>

    /** Daily sum over all endpoints, the basis of the `dailyTokenBudget` check. */
    @Query("SELECT COALESCE(SUM(u.tokenCost), 0) FROM CheaterStatsUsageDaily u WHERE u.usageDate = :date")
    fun sumTokensOnDate(@Param("date") date: LocalDate): Int

    @Query("SELECT COALESCE(SUM(u.tokenCost), 0) FROM CheaterStatsUsageDaily u WHERE u.usageDate BETWEEN :from AND :to")
    fun sumTokensBetween(@Param("from") from: LocalDate, @Param("to") to: LocalDate): Int
}

interface CheaterStatsKeyStatusRepository : JpaRepository<CheaterStatsKeyStatus, Long> {

    @Query("SELECT k FROM CheaterStatsKeyStatus k ORDER BY k.id ASC LIMIT 1")
    fun findFirst(): CheaterStatsKeyStatus?
}
