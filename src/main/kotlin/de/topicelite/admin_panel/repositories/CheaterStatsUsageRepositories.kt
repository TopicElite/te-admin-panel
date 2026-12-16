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
     * Atomarer Increment. **Kein** Lesen-Ändern-Speichern: der Zähler läuft im Connect-Pfad, und
     * zwei gleichzeitige Connects würden sich sonst gegenseitig überschreiben — ausgerechnet bei
     * einer Zahl, die den Geldverbrauch abbildet.
     *
     * Rückgabe ist die Zahl der geänderten Zeilen; `0` heißt „Zeile existiert noch nicht" und der
     * Service legt sie dann an.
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

    /** Tagessumme über alle Endpunkte — Grundlage der `dailyTokenBudget`-Prüfung. */
    @Query("SELECT COALESCE(SUM(u.tokenCost), 0) FROM CheaterStatsUsageDaily u WHERE u.usageDate = :date")
    fun sumTokensOnDate(@Param("date") date: LocalDate): Int

    @Query("SELECT COALESCE(SUM(u.tokenCost), 0) FROM CheaterStatsUsageDaily u WHERE u.usageDate BETWEEN :from AND :to")
    fun sumTokensBetween(@Param("from") from: LocalDate, @Param("to") to: LocalDate): Int
}

interface CheaterStatsKeyStatusRepository : JpaRepository<CheaterStatsKeyStatus, Long> {

    @Query("SELECT k FROM CheaterStatsKeyStatus k ORDER BY k.id ASC LIMIT 1")
    fun findFirst(): CheaterStatsKeyStatus?
}
