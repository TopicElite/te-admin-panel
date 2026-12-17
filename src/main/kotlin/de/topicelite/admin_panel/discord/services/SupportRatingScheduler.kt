package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.enums.SupportRatingStatus
import de.topicelite.admin_panel.services.support.SupportRatingService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/**
 * Works through the open rating threads: three reminders, deletion after the deadline (setting
 * `support-ratings.deadline-hours`, default 72 h: reminders after 24 h, 48 h and 60 h). The state lives
 * in `support_rating`, so a panel restart loses nothing.
 */
@BelongsToModule("support-ratings")
@Service
class SupportRatingScheduler(
    private val discordGateway: DiscordGateway,
    private val supportRatingService: SupportRatingService,
    private val supportRatingDiscordService: SupportRatingDiscordService,
) {
    private val logger = LoggerFactory.getLogger(SupportRatingScheduler::class.java)

    // fixedDelay instead of cron: a time zone is meaningless here. initialDelay gives JDA time.
    @Scheduled(fixedDelay = 5 * 60_000L, initialDelay = 2 * 60_000L)
    fun tick() {
        if (!discordGateway.sendsToDiscord()) return
        // Without a connection the thread cache is empty, and every thread would look deleted.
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
