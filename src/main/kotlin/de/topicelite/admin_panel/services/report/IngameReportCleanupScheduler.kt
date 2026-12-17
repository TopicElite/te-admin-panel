package de.topicelite.admin_panel.services.report

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.services.TicketSystemConfigService
import de.topicelite.admin_panel.entities.IngameReportShot
import de.topicelite.admin_panel.repositories.IngameReportPlayerRepository
import de.topicelite.admin_panel.repositories.IngameReportRepository
import de.topicelite.admin_panel.utils.logger
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Deletes `/report` images after the retention period (`TicketSystemConfig.reportImageRetentionDays`,
 * default 90). Counted from the ticket's closing; without a ticket (dev, rejected, failed) from the
 * report. Images stay while the ticket is open. The rows stay, the image state becomes `DELETED`. In
 * Discord the images remain in the thread and later in the transcript.
 */
@BelongsToModule("ingame-reports", runsWhenOff = true)
@Component
class IngameReportCleanupScheduler(
    private val reportRepository: IngameReportRepository,
    private val playerRepository: IngameReportPlayerRepository,
    private val ticketRepository: TicketRepository,
    private val ticketSystemConfigService: TicketSystemConfigService,
) {
    private val logger = logger()

    @Scheduled(cron = "0 10 4 * * *")
    fun cleanup() {
        val days = (ticketSystemConfigService.getConfig()?.reportImageRetentionDays ?: 90).coerceAtLeast(1).toLong()
        val now = utcNow()
        val limit = now.minusDays(days)
        var deleted = 0
        reportRepository.findAllByImagesDeletedAtIsNullAndCreatedAtBefore(limit).forEach { report ->
            val ticket = report.ticketId?.let { ticketRepository.findById(it).orElse(null) }
            if (ticket != null) {
                val open = ticket.status != TicketStatus.CLOSED && ticket.status != TicketStatus.DELETED
                val closedAt = ticket.closedAt
                if (open || (closedAt != null && closedAt.isAfter(limit))) return@forEach
            }
            val players = playerRepository.findAllByReportId(report.id!!)
            players.filter { it.screenshotPath != null }.forEach { p ->
                val path = Paths.get(p.screenshotPath!!)
                runCatching {
                    Files.deleteIfExists(path)
                    // Remove the report's folder once it is empty
                    path.parent?.let { dir -> Files.list(dir).use { if (it.findAny().isEmpty) Files.delete(dir) } }
                }.onFailure { logger.warn("Report #{}: image {} not deleted: {}", report.id, p.screenshotPath, it.message) }
                p.screenshotPath = null
                if (p.screenshotStatus == IngameReportShot.OK) p.screenshotStatus = IngameReportShot.DELETED
                deleted++
            }
            playerRepository.saveAll(players)
            report.imagesDeletedAt = now
            reportRepository.save(report)
        }
        if (deleted > 0) logger.info("Report images: {} files deleted after {} days", deleted, days)
    }
}
