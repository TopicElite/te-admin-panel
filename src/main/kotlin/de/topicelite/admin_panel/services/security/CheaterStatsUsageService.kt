package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.entities.CheaterStatsUsageDaily
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.repositories.CheaterStatsUsageDailyRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
class CheaterStatsUsageService(
    private val repository: CheaterStatsUsageDailyRepository,
) {
    private val logger = LoggerFactory.getLogger(CheaterStatsUsageService::class.java)

    /**
     * `REQUIRES_NEW` ist zwingend: der Token ist verbraucht, auch wenn die Connect-Transaktion
     * zurückrollt. Fehler beim Zählen werden geschluckt; die Statistik hält niemanden vom Server fern.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun record(endpoint: CheaterStatsEndpoint, source: String, tokenCost: Int, failed: Boolean = false) {
        val today = SystemTime.today()
        val errorDelta = if (failed) 1 else 0
        try {
            val updated = repository.increment(today, endpoint, source, tokenCost, errorDelta)
            if (updated == 0) {
                repository.save(
                    CheaterStatsUsageDaily(
                        usageDate = today,
                        endpoint = endpoint,
                        source = source,
                        callCount = 1,
                        tokenCost = tokenCost,
                        errorCount = errorDelta,
                    )
                )
            }
        } catch (e: Exception) {
            // Kann bei einem Wettlauf auf den Unique-Key passieren (beide Seiten sehen 0 Zeilen
            // und wollen anlegen). Ein zweiter Versuch auf den Increment reicht.
            try {
                repository.increment(today, endpoint, source, tokenCost, errorDelta)
            } catch (retry: Exception) {
                logger.warn("Could not record token usage (${endpoint.name}): ${retry.message}")
            }
        }
    }

    @Transactional(readOnly = true)
    fun tokensUsedToday(): Int = repository.sumTokensOnDate(SystemTime.today())

    @Transactional(readOnly = true)
    fun tokensUsedBetween(from: LocalDate, to: LocalDate): Int = repository.sumTokensBetween(from, to)

    @Transactional(readOnly = true)
    fun rowsBetween(from: LocalDate, to: LocalDate): List<CheaterStatsUsageDaily> =
        repository.findByUsageDateBetweenOrderByUsageDateDesc(from, to)
}
