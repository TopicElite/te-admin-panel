package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.repositories.CheaterStatsConfigRepository
import de.topicelite.admin_panel.discord.services.NotificationService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@BelongsToModule("cheaterstats")
@Service
class SecuritySchedulerService(
    private val cheaterStatsConfigRepository: CheaterStatsConfigRepository,
    private val notificationService: NotificationService,
    private val keyStatusService: CheaterStatsKeyStatusService,
    private val connection: CheaterStatsConnection,
) {
    private val logger = LoggerFactory.getLogger(SecuritySchedulerService::class.java)

    private var lastNotificationDate: LocalDateTime? = null
    private var lastNotificationSeverity: ExpirySeverity? = null

    @Scheduled(cron = "0 0 9 * * *")
    fun checkTokenExpiry() {
        logger.info("Running scheduled token expiry check...")

        val config = cheaterStatsConfigRepository.findFirst()
        if (config == null) {
            logger.debug("No CheaterStats config found, skipping token check")
            return
        }

        if (!connection.enabled()) {
            logger.debug("CheaterStats is disabled, skipping token check")
            return
        }

        // `apikeystats` zuerst: kostenlos und aktuell. Das von Hand gepflegte `tokenExpiresAt`
        // driftet, sobald jemand den Schlüssel verlängert und das Feld vergisst.
        val expiresAt = keyStatusService.get()?.effectiveExpiry ?: config.tokenExpiresAt
        if (expiresAt == null) {
            logger.debug("No token expiry date set")
            return
        }

        val daysUntilExpiry = ChronoUnit.DAYS.between(utcNow(), expiresAt)
        val severity = severityFor(daysUntilExpiry)
        if (severity == null) {
            logger.debug("CheaterStats token expires in $daysUntilExpiry days - OK")
            return
        }
        if (shouldSendNotification(severity)) {
            announce(severity, daysUntilExpiry)
            updateNotificationTracking(severity)
        }
    }

    private fun severityFor(daysUntilExpiry: Long): ExpirySeverity? = when {
        daysUntilExpiry < 0 -> ExpirySeverity.EXPIRED
        daysUntilExpiry <= CRITICAL_DAYS -> ExpirySeverity.CRITICAL
        daysUntilExpiry <= WARNING_DAYS -> ExpirySeverity.WARNING
        daysUntilExpiry <= INFO_DAYS -> ExpirySeverity.INFO
        else -> null
    }

    private fun announce(severity: ExpirySeverity, daysUntilExpiry: Long) {
        when (severity) {
            ExpirySeverity.EXPIRED -> {
                logger.warn("CheaterStats token has expired!")
                notificationService.sendTokenExpiredWarning()
            }
            ExpirySeverity.CRITICAL, ExpirySeverity.WARNING -> {
                logger.warn("CheaterStats token expires in $daysUntilExpiry days - ${severity.name}")
                notificationService.sendTokenExpiringSoon(daysUntilExpiry, severity.name)
            }
            ExpirySeverity.INFO -> {
                logger.info("CheaterStats token expires in $daysUntilExpiry days")
                notificationService.sendTokenExpiringSoon(daysUntilExpiry, severity.name)
            }
        }
    }

    /** Je Tag meldet jede Stufe nur einmal; eine höhere Stufe darf erneut melden. */
    private fun shouldSendNotification(severity: ExpirySeverity): Boolean {
        if (lastNotificationDate?.let(SystemTime::dateOf) != SystemTime.today()) return true
        return severity.priority > (lastNotificationSeverity?.priority ?: 0)
    }

    private fun updateNotificationTracking(severity: ExpirySeverity) {
        lastNotificationDate = utcNow()
        lastNotificationSeverity = severity
    }

    @Scheduled(initialDelay = STARTUP_DELAY_MS, fixedDelay = Long.MAX_VALUE)
    fun checkTokenExpiryOnStartup() {
        logger.info("Running startup token expiry check...")
        checkTokenExpiry()
    }

    private enum class ExpirySeverity(val priority: Int) { INFO(1), WARNING(2), CRITICAL(3), EXPIRED(4) }

    private companion object {
        const val CRITICAL_DAYS = 3
        const val WARNING_DAYS = 7
        const val INFO_DAYS = 14
        const val STARTUP_DELAY_MS = 30_000L
    }
}
