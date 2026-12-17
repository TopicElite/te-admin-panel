package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.time.DiscordTimestamps
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.utils.logger
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.settings.HouseRuleSettings
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.time.SystemTime
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration

/** Minutes before closing at which a reminder is sent (±1 minute each, the tick is one minute). */
private val REMINDER_MINUTES = listOf(360L, 180L, 120L, 60L, 30L, 15L, 5L)

/** From here on the urgent reminder is sent. */
private const val URGENT_MINUTES = 30L

private const val CHECK_INTERVAL_MS = 60_000L

@BelongsToModule("tickets")
@Component
class TicketAutocloseScheduler(
    private val ticketRepository: TicketRepository,
    private val ticketService: TicketService,
    private val discordGateway: DiscordGateway,
    private val templates: DiscordTemplateService,
    private val settings: SettingsService,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    /**
     * Only the sending instance; two with the same bot would otherwise remind and close twice.
     * Runs every full hour (system time zone) and sends only in the hour of the setting
     * `tickets.autoclose.reminder-hour` (default 19), so a changed hour applies without rescheduling.
     */
    @Scheduled(cron = "0 0 * * * ?")
    fun sendDailyReminders() {
        if (SystemTime.nowLocal().hour != settings.get(HouseRuleSettings.TICKET_AUTOCLOSE_REMINDER_HOUR)) return
        if (!discordGateway.sendsToDiscord()) return
        val now = utcNow()
        for (ticket in ticketRepository.findAllByStatus(TicketStatus.AUTOCLOSE)) {
            val autoCloseAt = ticket.autoCloseAt ?: continue
            if (!autoCloseAt.isAfter(now)) continue
            val channel = guild.getTextChannelById(ticket.textChannelId) ?: continue
            replaceReminder(ticket, channel, DiscordMessageKind.TICKET_AUTOCLOSE_REMINDER, "close.at" to DiscordTimestamps.full(autoCloseAt))
        }
    }

    @Scheduled(fixedDelay = CHECK_INTERVAL_MS)
    fun checkAutocloseTimes() {
        if (!discordGateway.sendsToDiscord()) return
        for (ticket in ticketRepository.findAllByStatus(TicketStatus.AUTOCLOSE)) {
            val now = utcNow()
            val autoCloseAt = ticket.autoCloseAt ?: continue
            if (!autoCloseAt.isAfter(now)) {
                ticketService.closeTicket(ticket, null, "Automatisch geschlossen (Autoclose)", automatic = true)
                logger.info("Auto-closed ticket #${ticket.number}")
                continue
            }
            val minutesLeft = Duration.between(now, autoCloseAt).toMinutes()
            val reminder = REMINDER_MINUTES.firstOrNull { minutesLeft in (it - 1)..(it + 1) } ?: continue
            val channel = guild.getTextChannelById(ticket.textChannelId) ?: continue
            val kind = if (reminder <= URGENT_MINUTES) DiscordMessageKind.TICKET_AUTOCLOSE_URGENT else DiscordMessageKind.TICKET_AUTOCLOSE_SOON
            replaceReminder(ticket, channel, kind, "remaining" to templates.durationLong(Duration.ofMinutes(reminder)))
        }
    }

    /** Deletes the previous reminder and remembers the new one. */
    private fun replaceReminder(ticket: Ticket, channel: TextChannel, kind: DiscordMessageKind, value: Pair<String, String>) {
        ticket.autoCloseReminderMessageId?.let { channel.deleteMessageById(it).queue(null) { } }
        val values = mapOf("player.mention" to "<@${ticket.openedBy.discordIdLong}>", value)
        val message = channel.sendMessage("")
            .useComponentsV2()
            .setComponents(templates.container(kind, values))
            .complete()
        ticket.autoCloseReminderMessageId = message?.idLong
        ticketRepository.save(ticket)
    }
}
