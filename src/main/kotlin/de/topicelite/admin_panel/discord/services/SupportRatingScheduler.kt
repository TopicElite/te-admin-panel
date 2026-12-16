package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.enums.SupportRatingStatus
import de.topicelite.admin_panel.services.support.SupportRatingService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/**
 * Arbeitet die offenen Bewertungs-Threads ab: drei Erinnerungen, Löschen nach der Frist (setting
 * `support-ratings.deadline-hours`, default 72 h: reminders after 24 h, 48 h and 60 h). Der Stand liegt in
 * `support_rating`, ein Panel-Neustart verliert also nichts.
 */
@BelongsToModule("support-ratings")
@Service
class SupportRatingScheduler(
    private val discordGateway: DiscordGateway,
    private val supportRatingService: SupportRatingService,
    private val supportRatingDiscordService: SupportRatingDiscordService,
) {
    private val logger = LoggerFactory.getLogger(SupportRatingScheduler::class.java)

    // fixedDelay statt cron — eine Zeitzone ist hier ohne Bedeutung. initialDelay gibt JDA Zeit.
    @Scheduled(fixedDelay = 5 * 60_000L, initialDelay = 2 * 60_000L)
    fun tick() {
        if (!discordGateway.sendsToDiscord()) return
        // Ohne Verbindung ist der Thread-Cache leer — dann sähe jeder Thread wie gelöscht aus.
        if (!supportRatingDiscordService.isConnected()) return

        val now = supportRatingService.now()
        val expiryHours = supportRatingService.expiryHours()
        supportRatingService.findWithOpenThread().forEach { rating ->
            val id = rating.id ?: return@forEach
            try {
                when {
                    supportRatingDiscordService.findThread(rating) == null ->
                        supportRatingService.markThreadClosed(id)

                    SupportRatingService.isExpired(rating.createdAt, now, expiryHours) -> {
                        supportRatingService.markThreadClosed(id)
                        supportRatingDiscordService.deleteThread(rating)
                    }

                    rating.status == SupportRatingStatus.OPEN -> {
                        val stage = SupportRatingService.dueReminderStage(rating.createdAt, rating.remindersSent, now, expiryHours)
                        if (stage != null && supportRatingDiscordService.sendReminder(rating, stage)) {
                            supportRatingService.markReminderSent(id, stage)
                        }
                    }
                }
            } catch (e: Exception) {
                logger.error("Could not process rating thread {}", id, e)
            }
        }
    }
}
