package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.CheaterStatsApiError
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import de.topicelite.admin_panel.repositories.CheaterStatsApiErrorRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/** Macht aus einem fehlgeschlagenen Aufruf eine Zeile in der Fehler-Tabelle **und** einen Discord-Post. */
@Service
class CheaterStatsErrorService(
    private val repository: CheaterStatsApiErrorRepository,
    private val notificationService: NotificationService,
    private val throttle: CheaterStatsAlertThrottle,
) {
    private val logger = LoggerFactory.getLogger(CheaterStatsErrorService::class.java)

    /**
     * `REQUIRES_NEW` ist zwingend: die Connect-Transaktion kann bei einer Abweisung zurückrollen,
     * und der Fehler verschwände ausgerechnet dann, wenn er etwas ausgelöst hat.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun record(
        endpoint: CheaterStatsEndpoint,
        type: CheaterStatsErrorType,
        httpStatus: Int?,
        message: String,
        responseBody: String?,
        requestUrl: String?,
        queryValue: String?,
        affectedDiscordId: DiscordId?,
        source: String,
        triggeredBy: WebUser? = null,
    ) {
        val now = utcNow()
        val safeMessage = message.take(500)
        val safeBody = responseBody?.take(2000)

        val stored = try {
            val existing = repository.findOpenBucket(endpoint, type, httpStatus, now.minusHours(1))
            if (existing?.id != null) {
                repository.bumpOccurrence(existing.id!!, now, safeMessage, safeBody)
                existing.occurrenceCount + 1
            } else {
                repository.save(
                    CheaterStatsApiError(
                        endpoint = endpoint,
                        errorType = type,
                        httpStatus = httpStatus,
                        message = safeMessage,
                        responseBody = safeBody,
                        requestUrl = redactUrl(requestUrl),
                        queryValue = queryValue,
                        affectedDiscordId = affectedDiscordId?.value,
                        firstOccurredAt = now,
                        lastOccurredAt = now,
                        source = source,
                        triggeredBy = triggeredBy,
                    )
                )
                1
            }
        } catch (e: Exception) {
            // Das Protokollieren eines Fehlers darf niemals der Grund sein, dass ein Spieler
            // nicht auf den Server kommt.
            logger.error("Could not save CheaterStats error: ${e.message}", e)
            1
        }

        logger.warn(
            "CheaterStats {} failed: {} (HTTP {}) — {} [{}x, source={}]",
            endpoint.path, type.name, httpStatus ?: "-", safeMessage, stored, source,
        )

        if (throttle.shouldAlert(endpoint, type)) {
            notificationService.sendCheaterStatsApiError(
                endpointName = endpoint.displayName,
                endpointPath = endpoint.path,
                errorTypeName = type.displayName,
                hint = type.hint,
                httpStatus = httpStatus,
                message = safeMessage,
                responseBody = safeBody,
                affectedDiscordId = affectedDiscordId,
                occurrenceCount = stored,
            )
        }
    }

    /** Entwarnung, sobald ein Endpunkt nach einer Störung wieder antwortet. */
    fun markRecovered(endpoint: CheaterStatsEndpoint) {
        if (throttle.markRecovered(endpoint)) {
            notificationService.sendCheaterStatsApiRestored()
        }
    }

    @Transactional(readOnly = true)
    fun findAllPaged(pageable: Pageable): Page<CheaterStatsApiError> = repository.findAllPaged(pageable)

    @Transactional(readOnly = true)
    fun countOpen(): Long = repository.countByAcknowledgedAtIsNull()

    @Transactional
    fun acknowledge(id: Long, by: WebUser): Boolean {
        val error = repository.findById(id).orElse(null) ?: return false
        error.acknowledgedAt = utcNow()
        error.acknowledgedBy = by
        repository.save(error)
        return true
    }

    /** Der Token steht im Header; die Redaktion schützt, falls er je in die Query gerät. */
    private fun redactUrl(url: String?): String? = url
        ?.replace(Regex("(?i)(token|key|authorization)=[^&]*"), "$1=***")
        ?.take(500)
}
