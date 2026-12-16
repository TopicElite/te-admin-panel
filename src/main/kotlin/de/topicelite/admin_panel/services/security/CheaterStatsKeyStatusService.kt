package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.entities.CheaterStatsKeyStatus
import de.topicelite.admin_panel.repositories.CheaterStatsKeyStatusRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDateTime

/** Hält den Kontingent-Stand aus `apikeystats` fest; der Endpunkt kostet 0 Tokens und darf häufig laufen. */
@Service
class CheaterStatsKeyStatusService(
    private val repository: CheaterStatsKeyStatusRepository,
    private val queryService: CheaterStatsQueryService,
    private val policyService: CheaterStatsPolicyService,
    private val usageService: CheaterStatsUsageService,
    private val errorService: CheaterStatsErrorService,
    private val connection: CheaterStatsConnection,
) {
    private val logger = LoggerFactory.getLogger(CheaterStatsKeyStatusService::class.java)
    private val mapper = jacksonObjectMapper()

    @Transactional(readOnly = true)
    fun get(): CheaterStatsKeyStatus? = repository.findFirst()

    /** @return `true` bei Erfolg; Fehlschläge landen in [CheaterStatsKeyStatus.lastError], damit die Karte alte Zahlen als alt zeigt. */
    @Transactional
    fun refresh(source: String = "scheduler"): Boolean {
        val config = policyService.getConfig()
        if (!connection.enabled()) return false

        val status = repository.findFirst() ?: CheaterStatsKeyStatus()

        return when (val result = queryService.fetchKeyStats(config)) {
            is CheaterStatsCallResult.Success -> {
                try {
                    val r = mapper.readValue(result.rawBody, ApiKeyStatsResponse::class.java)
                    status.planName = r.planName
                    status.tokenMode = r.tokenMode
                    status.tokensUsed = r.tokensUsed
                    status.tokensLimit = r.tokensLimit
                    status.tokensRemaining = r.tokensRemaining
                    status.usagePercent = r.usagePercent
                    status.tokensResetAt = parseIso(r.tokensResetAt)
                    status.planExpiresAt = parseIso(r.planExpiresAt)
                    status.keyExpiresAt = parseIso(r.keyExpiresAt)
                    status.fetchedAt = utcNow()
                    status.lastError = null
                    repository.save(status)
                    usageService.record(de.topicelite.admin_panel.enums.CheaterStatsEndpoint.APIKEY_STATS, source, 0)
                    true
                } catch (e: Exception) {
                    status.lastError = "Antwort nicht lesbar: ${e.message?.take(300)}"
                    repository.save(status)
                    logger.warn("apikeystats not readable: ${e.message}")
                    false
                }
            }

            is CheaterStatsCallResult.Rejected -> {
                status.lastError = "HTTP ${result.httpStatus}: ${result.type.displayName}"
                repository.save(status)
                errorService.record(
                    endpoint = de.topicelite.admin_panel.enums.CheaterStatsEndpoint.APIKEY_STATS,
                    type = result.type, httpStatus = result.httpStatus,
                    message = "Kontingent-Abfrage abgelehnt", responseBody = result.body,
                    requestUrl = null, queryValue = null, affectedDiscordId = null, source = source,
                )
                false
            }

            is CheaterStatsCallResult.Unreachable -> {
                status.lastError = result.cause.take(300)
                repository.save(status)
                // Keine Discord-Meldung: einen echten Ausfall meldet schon der Connect-Pfad.
                logger.warn("apikeystats not reachable: ${result.cause}")
                false
            }

            is CheaterStatsCallResult.Skipped -> false
        }
    }

    /** ISO-8601 mit `Z` → lokale Zeit. Unlesbare Werte werden zu `null` statt zu einer Exception. */
    private fun parseIso(value: String?): LocalDateTime? {
        if (value.isNullOrBlank()) return null
        return try {
            SystemTime.fromInstant(Instant.parse(value))
        } catch (e: Exception) {
            null
        }
    }
}
