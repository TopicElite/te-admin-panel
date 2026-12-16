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
 * Löscht die Bilder von `/report` nach Ablauf der Aufbewahrung
 * (`TicketSystemConfig.reportImageRetentionDays`, Standard 90). Gezählt ab dem Schließen des
 * Tickets; ohne Ticket (Dev, abgelehnt, gescheitert) ab dem Report. Solange das Ticket offen ist,
 * bleiben die Bilder. Die Zeilen bleiben, Bild-Status wird `DELETED`. In Discord liegen die Bilder
 * weiter im Thread bzw. später im Transkript.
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
                    // Ordner des Reports mit entfernen, sobald er leer ist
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
