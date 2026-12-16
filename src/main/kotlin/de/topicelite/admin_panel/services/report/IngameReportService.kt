package de.topicelite.admin_panel.services.report

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.entities.TicketModalField
import de.topicelite.admin_panel.discord.entities.TicketSystemConfig
import de.topicelite.admin_panel.discord.enums.ModalFieldStyle
import de.topicelite.admin_panel.discord.services.TicketCategoryService
import de.topicelite.admin_panel.discord.services.TicketCommandService
import de.topicelite.admin_panel.discord.services.TicketFormAnswer
import de.topicelite.admin_panel.discord.services.TicketOpener
import de.topicelite.admin_panel.discord.services.TicketService
import de.topicelite.admin_panel.discord.services.TicketSystemConfigService
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.entities.IngameReport
import de.topicelite.admin_panel.entities.IngameReportPlayer
import de.topicelite.admin_panel.entities.IngameReportShot
import de.topicelite.admin_panel.entities.IngameReportStatus
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.IngameReportBlockRepository
import de.topicelite.admin_panel.repositories.IngameReportPlayerRepository
import de.topicelite.admin_panel.repositories.IngameReportRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.utils.logger
import jakarta.annotation.PreDestroy
import net.dv8tion.jda.api.entities.Guild
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.LocalDateTime
import java.util.Base64

/**
 * `/report` aus dem Spiel: Schnappschuss prüfen und speichern, Ticket mit internem Thread eröffnen
 * (nur die sendende Instanz), Screenshots annehmen. Tiefe: `docs/handbook/discord.md#reports`.
 *
 * Bewusst **kein** `@Transactional` auf Klassenebene: Discord-Aufrufe dauern, und die Bild-Posts
 * laufen auf dem eigenen Thread von [IngameReportImagePoster].
 */
@Service
class IngameReportService(
    private val reportRepository: IngameReportRepository,
    private val playerRepository: IngameReportPlayerRepository,
    private val blockRepository: IngameReportBlockRepository,
    private val ticketSystemConfigService: TicketSystemConfigService,
    private val ticketCategoryService: TicketCategoryService,
    private val ticketCommandService: TicketCommandService,
    private val ticketService: TicketService,
    private val userService: UserService,
    private val discordGateway: DiscordGateway,
    mainConfig: MainConfig,
    private val primaryServer: PrimaryServer,
    private val dataDir: PanelDataDir,
    private val templates: DiscordTemplateService,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private val snapshotPost = IngameReportSnapshotPost(templates, mainConfig, userService, logger)

    private val imagePoster = IngameReportImagePoster(reportRepository, playerRepository, discordGateway, logger)

    @PreDestroy
    fun shutdown() { imagePoster.shutdown() }

    /** Ablageort der Bilder: im Datenordner, `report-images/<reportId>/<serverId>.<ext>`. */
    val imageRoot: Path get() = dataDir.reportImages

    fun fiveMConfig(): IngameReportFiveMConfig {
        val cfg = ticketSystemConfigService.getConfig()
        return IngameReportFiveMConfig(
            enabled = cfg?.reportCategoryId != null,
            radius = cfg?.reportRadius ?: DEFAULT_RADIUS,
            maxPlayers = cfg?.reportMaxPlayers ?: DEFAULT_MAX_PLAYERS,
            cooldownSeconds = (cfg?.reportCooldownMinutes ?: DEFAULT_COOLDOWN_MINUTES) * SECONDS_PER_MINUTE,
            screenshots = cfg?.reportScreenshots ?: true,
            screenshotStaff = cfg?.reportScreenshotStaff ?: true,
        )
    }

    /** Grund fürs Protokoll und Meldung an den Melder. */
    private data class Refusal(val reason: String, val message: String)

    /** Wie `TicketCommandService.createTicket` in einer Transaktion (Lazy-Felder von `User` in `openTicket`). */
    @Transactional
    fun create(req: IngameReportCreateRequest): IngameReportCreateResult {
        val result = createReport(req)
        // Owner switch "notify captured players": te_staff shows this text to everyone captured except the reporter.
        val notify = result.accepted && result.reportId != null && ticketSystemConfigService.getConfig()?.reportNotifyPlayers == true
        return if (notify) result.copy(capturedNotice = templates.gameText(GameTextKind.REPORT_CAPTURED)) else result
    }

    private fun createReport(req: IngameReportCreateRequest): IngameReportCreateResult {
        val now = utcNow()
        val reporterId = DiscordId.orNull(req.reporterDiscordId?.toLongOrNull())
        val topic = IngameReportTexts.cleanTopic(req.topic)
        fun refuse(refusal: Refusal) = reject(req, reporterId, topic, now, refusal)

        val cfg = ticketSystemConfigService.getConfig()
        val categoryId = cfg?.reportCategoryId
        if (cfg == null || categoryId == null)
            return IngameReportCreateResult(false, "Reports sind gerade ausgeschaltet. Melde dich bitte über ein Discord-Ticket.")
        IngameReportTexts.validateTopic(topic)?.let { return IngameReportCreateResult(false, it) }
        val reporter = reporterId
            ?: return refuse(Refusal("ohne Discord-ID", "Ich finde dein Discord-Konto nicht. Starte FiveM mit geöffnetem Discord und versuch es erneut."))
        reporterRefusal(reporter, cfg, now)?.let { return refuse(it) }

        val user = userService.getUserByDiscordIdLong(reporter)
            ?: return refuse(Refusal("unbekannt im Panel", "Dein Discord-Konto ist dem Panel nicht bekannt. Melde dich bitte über ein Discord-Ticket."))
        val member = if (discordGateway.canSend()) guild.getMemberById(reporter.value) else null
        if (discordGateway.canSend() && member == null)
            return refuse(Refusal("nicht im Discord", "Ich finde dich nicht auf dem Discord-Server. Tritt ihm bei und versuch es erneut."))

        val report = snapshot(req, reporter, topic, now)
        if (report.players.none { it.reporter }) {
            // te_staff schickt den Melder immer mit; fehlt er, ist der Schnappschuss kaputt
            return refuse(Refusal("Melder fehlt im Schnappschuss", "Der Report ließ sich nicht erstellen. Versuch es bitte erneut."))
        }
        reportRepository.save(report)

        if (!discordGateway.canSend()) {
            imagePoster.scheduleFlushes(report.id!!)
            return IngameReportCreateResult(true,
                "Report #${report.id} wurde gespeichert. Ein Discord-Ticket öffnet dieser Server nicht.",
                reportId = report.id)
        }
        return openTicket(report, categoryId, reporter, member?.user?.name ?: user.username, user)
    }

    /** Prüfungen nach der Discord-ID, in fester Reihenfolge: Report-Verbot, Abklingzeit, Stundengrenze. */
    private fun reporterRefusal(reporter: DiscordId, cfg: TicketSystemConfig, now: LocalDateTime): Refusal? {
        if (blockRepository.findByDiscordId(reporter.value) != null)
            return Refusal("Report-Verbot", "Du kannst aktuell keine Reports erstellen. Melde dich bitte über ein Discord-Ticket.")

        val cooldown = Duration.ofMinutes(cfg.reportCooldownMinutes.toLong())
        reportRepository.findFirstByReporterDiscordIdAndStatusInOrderByCreatedAtDesc(reporter.value, ACCEPTED)?.let { last ->
            val until = last.createdAt.plus(cooldown)
            if (until.isAfter(now)) {
                val minutes = Duration.between(now, until).toMinutes() + 1
                return Refusal("Abklingzeit", "Du kannst erst in $minutes ${if (minutes == 1L) "Minute" else "Minuten"} wieder einen Report erstellen.")
            }
        }
        if (reportRepository.countByStatusInAndCreatedAtAfter(ACCEPTED, now.minusHours(1)) >= cfg.reportHourlyLimit)
            return Refusal("Stundengrenze", "Gerade gehen sehr viele Reports ein. Versuch es in ein paar Minuten erneut oder öffne ein Discord-Ticket.")
        return null
    }

    /** Auch ein abgelehnter Report wird gespeichert (`REJECTED`, mit Grund). */
    private fun reject(req: IngameReportCreateRequest, reporterId: DiscordId?, topic: String, now: LocalDateTime, refusal: Refusal): IngameReportCreateResult {
        reportRepository.save(IngameReport(
            reporterDiscordId = reporterId?.value ?: NO_REPORTER, reporterServerId = req.reporterServerId, topic = topic,
            createdAt = now, server = serverKey(), status = IngameReportStatus.REJECTED, rejectReason = refusal.reason,
            posX = req.x, posY = req.y, posZ = req.z, bucket = req.bucket, radius = req.radius,
        ))
        logger.info("Report from {} ({}) refused: {}", reporterId?.value ?: NO_REPORTER, req.reporterServerId, refusal.reason)
        return IngameReportCreateResult(false, refusal.message)
    }

    private fun snapshot(req: IngameReportCreateRequest, reporter: DiscordId, topic: String, now: LocalDateTime): IngameReport {
        val report = IngameReport(
            reporterDiscordId = reporter.value, reporterServerId = req.reporterServerId, topic = topic, createdAt = now,
            server = serverKey(), status = IngameReportStatus.SAVED,
            posX = req.x, posY = req.y, posZ = req.z, bucket = req.bucket, radius = req.radius, omittedCount = req.omitted.coerceAtLeast(0),
        )
        report.players = req.players.take(MAX_PLAYERS).map { toEntity(it, report) }.toMutableList()
        return report
    }

    private fun openTicket(report: IngameReport, categoryId: Long, reporter: DiscordId, openerName: String, user: User): IngameReportCreateResult {
        val category = runCatching { ticketCategoryService.getById(categoryId) }.getOrNull()
            ?: return failTicket(report, "Kategorie $categoryId fehlt")
        var ticketError: String? = null
        val opened = ticketCommandService.openTicket(
            TicketOpener.of(reporter, openerName),
            category, user, openingAnswers(report, category),
        ) { ticketError = it }
            ?: return failTicket(report, ticketError ?: "Ticket nicht angelegt")

        report.status = IngameReportStatus.TICKET
        report.ticketId = opened.ticket.id
        report.ticketNumber = opened.ticket.number
        report.ticketChannelId = opened.channel.idLong
        val thread = runCatching { ticketService.openInternThread(opened.ticket, null) }
            .onFailure { logger.error("Report #{}: internal thread not created", report.id, it) }
            .getOrNull()
        report.threadId = thread?.idLong
        reportRepository.save(report)
        if (thread != null) snapshotPost.post(thread, report)
        imagePoster.scheduleFlushes(report.id!!)

        val number = opened.ticket.number.toString().padStart(TICKET_NUMBER_DIGITS, '0')
        return IngameReportCreateResult(true,
            "Ticket #$number wurde eröffnet. Alle Spieler in der Nähe wurden mit an den Support gemeldet.",
            reportId = report.id, ticketNumber = opened.ticket.number)
    }

    private fun failTicket(report: IngameReport, reason: String): IngameReportCreateResult {
        report.status = IngameReportStatus.TICKET_FAILED
        report.rejectReason = IngameReportTexts.plain(reason).take(REJECT_REASON_MAX)
        reportRepository.save(report)
        imagePoster.scheduleFlushes(report.id!!)
        logger.warn("Report #{}: ticket not opened: {}", report.id, reason)
        return IngameReportCreateResult(true,
            "Dein Report #${report.id} ist gespeichert, aber das Ticket ließ sich gerade nicht eröffnen. " +
                "Das Team sieht ihn trotzdem. ${IngameReportTexts.plain(reason)}".trim(),
            reportId = report.id)
    }

    private fun serverKey() = primaryServer.main()?.name.orEmpty()

    private fun toEntity(p: IngameReportPlayerDto, report: IngameReport) = IngameReportPlayer(
        report = report,
        serverId = p.serverId,
        discordId = p.discordId?.toLongOrNull()?.takeIf { it > 0 },
        fivemName = p.fivemName.take(100),
        charName = p.charName.take(100),
        charIdentifier = p.identifier.take(64),
        job = p.job.take(100),
        jobGrade = p.jobGrade.take(100),
        posX = p.x, posY = p.y, posZ = p.z,
        distance = p.distance, heightDiff = p.heightDiff,
        vehicleModel = p.vehicleModel?.take(64), vehiclePlate = p.vehiclePlate?.take(16), vehicleSeat = p.vehicleSeat,
        weapon = p.weapon?.take(64),
        health = p.health, armour = p.armour, dead = p.dead, onDuty = p.onDuty, reporter = p.reporter,
        screenshotStatus = if (p.screenshot == "pending") IngameReportShot.PENDING else IngameReportShot.SKIPPED,
    )

    /** Öffentlicher Teil ohne Namen und Anzahl — die stehen nur im internen Thread. Die Felder werden nie gespeichert. */
    private fun openingAnswers(report: IngameReport, category: TicketCategory): List<TicketFormAnswer> {
        fun field(label: String, order: Int) = TicketModalField(category = category, label = label, style = ModalFieldStyle.PARAGRAPH, sortOrder = order)
        return listOf(
            TicketFormAnswer(field("Thema", 0), report.topic),
            TicketFormAnswer(field("Zeitpunkt", 1), "${SystemTime.format(report.createdAt, IngameReportTexts.TIME_PATTERN)} · ${IngameReportTexts.serverLabel(report.server)}"),
            TicketFormAnswer(field("Spieler in der Nähe", 2), "Alle Spieler in der Nähe wurden mit an den Support gemeldet."),
        )
    }

    /** Ergebnis für den Controller: HTTP-Status + Meldung (geht nur ins FiveM-Log). */
    data class ShotResult(val status: Int, val message: String)

    fun receiveScreenshot(reportId: Long, req: IngameReportScreenshotRequest): ShotResult {
        val report = reportRepository.findById(reportId).orElse(null) ?: return ShotResult(404, "Report unbekannt")
        if (report.status == IngameReportStatus.REJECTED) return ShotResult(409, "Report abgelehnt")
        if (report.imagesFinalAt != null) return ShotResult(410, "zu spät, Bilder sind abgeschlossen")
        val player = playerRepository.findByReportIdAndServerId(reportId, req.serverId) ?: return ShotResult(404, "Spieler nicht im Report")
        if (player.screenshotStatus != IngameReportShot.PENDING) return ShotResult(409, "Bild schon erhalten")

        val image = req.image
        val result = if (image.isNullOrBlank()) recordFailure(player, req.error) else store(reportId, player, image)
        if (result.status == HTTP_OK) imagePoster.afterShot(reportId, report.imagesPostedAt != null)
        return result
    }

    private fun recordFailure(player: IngameReportPlayer, error: String?): ShotResult {
        player.screenshotStatus = if (error == "timeout") IngameReportShot.TIMEOUT else IngameReportShot.FAILED
        playerRepository.save(player)
        return ShotResult(HTTP_OK, "Fehlschlag vermerkt")
    }

    private fun store(reportId: Long, player: IngameReportPlayer, image: String): ShotResult {
        val bytes = try {
            Base64.getMimeDecoder().decode(image.substringAfter("base64,"))
        } catch (e: IllegalArgumentException) {
            return ShotResult(400, "kein gültiges Base64")
        }
        if (bytes.size > MAX_IMAGE_BYTES) return ShotResult(413, "Bild zu groß (${bytes.size} Bytes)")
        val ext = IngameReportImageFormat.extensionOf(bytes) ?: return ShotResult(415, "kein JPEG/PNG/WebP")
        val file = imageRoot.resolve(reportId.toString()).resolve("${player.serverId}.$ext")
        Files.createDirectories(file.parent)
        Files.write(file, bytes)
        player.screenshotStatus = IngameReportShot.OK
        player.screenshotPath = file.toString()
        player.screenshotBytes = bytes.size
        playerRepository.save(player)
        return ShotResult(HTTP_OK, "Bild gespeichert")
    }

    companion object {
        /** Obergrenze aus der Panel-Konfiguration (Prüfung 1–25), hier als harte Sicherung. */
        const val MAX_PLAYERS = 25
        const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
        const val UPLOAD_BUDGET_BYTES = 25L * 1024 * 1024
        const val FIRST_POST_SECONDS = 20L
        const val FINAL_SECONDS = 60L
        private const val DEFAULT_RADIUS = 30
        private const val DEFAULT_MAX_PLAYERS = 15
        private const val DEFAULT_COOLDOWN_MINUTES = 10
        private const val SECONDS_PER_MINUTE = 60

        /** Spalte `reporter_discord_id` eines abgelehnten Reports ohne gültige Discord-ID. */
        private const val NO_REPORTER = 0L
        private const val TICKET_NUMBER_DIGITS = 4
        private const val REJECT_REASON_MAX = 255
        private const val HTTP_OK = 200
        private val ACCEPTED = listOf(IngameReportStatus.TICKET, IngameReportStatus.SAVED)
    }
}
