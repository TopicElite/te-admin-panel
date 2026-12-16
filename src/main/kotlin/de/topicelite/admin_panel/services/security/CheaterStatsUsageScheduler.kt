package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.services.NotificationService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/** Hält den Kontingent-Stand aktuell und warnt, bevor er aufgebraucht ist; `apikeystats` ist kostenlos, daher der enge Takt. */
@BelongsToModule("cheaterstats")
@Service
class CheaterStatsUsageScheduler(
    private val keyStatusService: CheaterStatsKeyStatusService,
    private val notificationService: NotificationService,
) {
    private val logger = LoggerFactory.getLogger(CheaterStatsUsageScheduler::class.java)

    /** Je Tag meldet jede Stufe nur einmal, eine höhere darf erneut melden. */
    private var lastNotifiedStage: Int = 0
    private var lastNotifiedDay: java.time.LocalDate? = null

    @Scheduled(cron = "0 */15 * * * *")
    fun refreshKeyStatus() {
        val ok = keyStatusService.refresh()
        if (!ok) return
        checkThresholds()
    }

    /** Einmaliger Abruf kurz nach dem Start, damit die Karte nicht 15 Minuten leer bleibt. */
    @Scheduled(initialDelay = 45_000, fixedDelay = Long.MAX_VALUE)
    fun refreshOnStartup() {
        refreshKeyStatus()
    }

    private fun checkThresholds() {
        val status = keyStatusService.get() ?: return
        val percent = status.usagePercent ?: return
        val today = SystemTime.today()

        val stage = when {
            percent >= 100.0 -> 3
            percent >= 90.0 -> 2
            percent >= 80.0 -> 1
            else -> 0
        }
        if (stage == 0) {
            // Nach einem Kontingent-Reset wieder scharf schalten.
            lastNotifiedStage = 0
            return
        }

        val newDay = lastNotifiedDay != today
        if (!newDay && stage <= lastNotifiedStage) return

        lastNotifiedDay = today
        lastNotifiedStage = stage

        val severity = when (stage) {
            3 -> "CRITICAL"
            2 -> "WARNING"
            else -> "INFO"
        }
        logger.warn("CheaterStats quota at {} % ({}/{})", percent, status.tokensUsed, status.tokensLimit)
        notificationService.sendCheaterStatsQuotaWarning(
            usagePercent = percent,
            tokensUsed = status.tokensUsed,
            tokensLimit = status.tokensLimit,
            tokensRemaining = status.tokensRemaining,
            resetAt = status.tokensResetAt?.toString(),
            severity = severity,
        )
    }
}
