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
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.StoredText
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
 * In-game `/report`: validates and stores the snapshot, opens a ticket with an internal thread (sending
 * instance only), accepts screenshots. Details: `docs/handbook/discord.md#reports`.
 *
 * Deliberately **no** class-level `@Transactional`: Discord calls take time, and the image posts run on
 * the dedicated thread of [IngameReportImagePoster].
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
    private val bot: BotTexts,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private val snapshotPost = IngameReportSnapshotPost(templates, mainConfig, userService, bot, logger)

    private val imagePoster = IngameReportImagePoster(reportRepository, playerRepository, discordGateway, bot, logger)

    @PreDestroy
    fun shutdown() { imagePoster.shutdown() }

    /** Image location in the data folder: `report-images/<reportId>/<serverId>.<ext>`. */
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

    /**
     * [reason] = stored token (`rejectReason`, shown in the reader's language), [message] = text for the
     * reporter in the game, in the system language.
     */
    private data class Refusal(val reason: String, val message: String)

    /** Like `TicketCommandService.createTicket`, in one transaction (lazy fields of `User` in `openTicket`). */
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
            return IngameReportCreateResult(false, bot.get("bot.reports.game.disabled"))
        IngameReportTexts.validateTopic(topic, bot)?.let { return IngameReportCreateResult(false, it) }
        val reporter = reporterId
            ?: return refuse(Refusal(StoredText.of("activity.reports.reject.no-discord-id"), bot.get("bot.reports.game.no-discord-id")))
        reporterRefusal(reporter, cfg, now)?.let { return refuse(it) }

        val user = userService.getUserByDiscordIdLong(reporter)
            ?: return refuse(Refusal(StoredText.of("activity.reports.reject.unknown-in-panel"), bot.get("bot.reports.game.unknown-in-panel")))
        val member = if (discordGateway.canSend()) guild.getMemberById(reporter.value) else null
        if (discordGateway.canSend() && member == null)
            return refuse(Refusal(StoredText.of("activity.reports.reject.not-in-discord"), bot.get("bot.reports.game.not-in-discord")))

        val report = snapshot(req, reporter, topic, now)
        if (report.players.none { it.reporter }) {
            // te_staff always includes the reporter; if missing, the snapshot is broken
            return refuse(Refusal(StoredText.of("activity.reports.reject.reporter-missing"), bot.get("bot.reports.game.reporter-missing")))
        }
        reportRepository.save(report)

        if (!discordGateway.canSend()) {
            imagePoster.scheduleFlushes(report.id!!)
            return IngameReportCreateResult(true,
                bot.get("bot.reports.game.saved", report.id.toString()),
                reportId = report.id)
        }
        return openTicket(report, categoryId, reporter, member?.user?.name ?: user.username, user)
    }

    /** Checks by Discord ID, in fixed order: report ban, cooldown, hourly limit. */
    private fun reporterRefusal(reporter: DiscordId, cfg: TicketSystemConfig, now: LocalDateTime): Refusal? {
        if (blockRepository.findByDiscordId(reporter.value) != null)
            return Refusal(StoredText.of("activity.reports.reject.banned"), bot.get("bot.reports.game.banned"))

        val cooldown = Duration.ofMinutes(cfg.reportCooldownMinutes.toLong())
        reportRepository.findFirstByReporterDiscordIdAndStatusInOrderByCreatedAtDesc(reporter.value, ACCEPTED)?.let { last ->
            val until = last.createdAt.plus(cooldown)
            if (until.isAfter(now)) {
                val minutes = Duration.between(now, until).toMinutes() + 1
                return Refusal(StoredText.of("activity.reports.reject.cooldown"), bot.get("bot.reports.game.cooldown", minutes))
            }
        }
        if (reportRepository.countByStatusInAndCreatedAtAfter(ACCEPTED, now.minusHours(1)) >= cfg.reportHourlyLimit)
            return Refusal(StoredText.of("activity.reports.reject.hourly-limit"), bot.get("bot.reports.game.hourly-limit"))
        return null
    }

    /** A rejected report is stored too (`REJECTED`, with reason). */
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
            ?: return failTicket(report, StoredText.of("activity.reports.reject.category-missing", categoryId.toString()))
        var ticketError: String? = null
        val opened = ticketCommandService.openTicket(
            TicketOpener.of(reporter, openerName),
            category, user, openingAnswers(report, category),
        ) { ticketError = it }
            ?: return failTicket(report, ticketError ?: StoredText.of("activity.reports.reject.ticket-not-created"))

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
            bot.get("bot.reports.game.ticket-opened", number),
            reportId = report.id, ticketNumber = opened.ticket.number)
    }

    /** [reason] = token or the plain error of the ticket opening; stored as is, shown to the player in the system language. */
    private fun failTicket(report: IngameReport, reason: String): IngameReportCreateResult {
        report.status = IngameReportStatus.TICKET_FAILED
        report.rejectReason = IngameReportTexts.plain(reason).take(REJECT_REASON_MAX)
        reportRepository.save(report)
        imagePoster.scheduleFlushes(report.id!!)
        logger.warn("Report #{}: ticket not opened: {}", report.id, reason)
        val shown = IngameReportTexts.plain(StoredText.resolve(reason) { bot.get(it) }.orEmpty())
        return IngameReportCreateResult(true,
            bot.get("bot.reports.game.ticket-failed", report.id.toString(), shown).trim(),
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

    /** Public part without names and count, which only appear in the internal thread. The fields are never stored. */
    private fun openingAnswers(report: IngameReport, category: TicketCategory): List<TicketFormAnswer> {
        fun field(label: String, order: Int) = TicketModalField(category = category, label = label, style = ModalFieldStyle.PARAGRAPH, sortOrder = order)
        return listOf(
            TicketFormAnswer(field(bot.get("bot.reports.answer.topic"), 0), report.topic),
            TicketFormAnswer(field(bot.get("bot.reports.answer.time"), 1), "${SystemTime.format(report.createdAt, IngameReportTexts.TIME_PATTERN)} · ${IngameReportTexts.serverLabel(report.server, bot)}"),
            TicketFormAnswer(field(bot.get("bot.reports.answer.nearby"), 2), bot.get("bot.reports.answer.nearby.value")),
        )
    }

    /** Result for the controller: HTTP status + message (only goes to the FiveM log). */
    data class ShotResult(val status: Int, val message: String)

    fun receiveScreenshot(reportId: Long, req: IngameReportScreenshotRequest): ShotResult {
        val report = reportRepository.findById(reportId).orElse(null) ?: return ShotResult(404, "unknown report")
        if (report.status == IngameReportStatus.REJECTED) return ShotResult(409, "report rejected")
        if (report.imagesFinalAt != null) return ShotResult(410, "too late, images are closed")
        val player = playerRepository.findByReportIdAndServerId(reportId, req.serverId) ?: return ShotResult(404, "player not in the report")
        if (player.screenshotStatus != IngameReportShot.PENDING) return ShotResult(409, "image already received")

        val image = req.image
        val result = if (image.isNullOrBlank()) recordFailure(player, req.error) else store(reportId, player, image)
        if (result.status == HTTP_OK) imagePoster.afterShot(reportId, report.imagesPostedAt != null)
        return result
    }

    private fun recordFailure(player: IngameReportPlayer, error: String?): ShotResult {
        player.screenshotStatus = if (error == "timeout") IngameReportShot.TIMEOUT else IngameReportShot.FAILED
        playerRepository.save(player)
        return ShotResult(HTTP_OK, "failure recorded")
    }

    private fun store(reportId: Long, player: IngameReportPlayer, image: String): ShotResult {
        val bytes = try {
            Base64.getMimeDecoder().decode(image.substringAfter("base64,"))
        } catch (e: IllegalArgumentException) {
            return ShotResult(400, "not valid Base64")
        }
        if (bytes.size > MAX_IMAGE_BYTES) return ShotResult(413, "image too large (${bytes.size} bytes)")
        val ext = IngameReportImageFormat.extensionOf(bytes) ?: return ShotResult(415, "not a JPEG/PNG/WebP")
        val file = imageRoot.resolve(reportId.toString()).resolve("${player.serverId}.$ext")
        Files.createDirectories(file.parent)
        Files.write(file, bytes)
        player.screenshotStatus = IngameReportShot.OK
        player.screenshotPath = file.toString()
        player.screenshotBytes = bytes.size
        playerRepository.save(player)
        return ShotResult(HTTP_OK, "image stored")
    }

    companion object {
        /** Upper bound from the panel configuration (validated 1–25), repeated here as a hard safeguard. */
        const val MAX_PLAYERS = 25
        const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
        const val UPLOAD_BUDGET_BYTES = 25L * 1024 * 1024
        const val FIRST_POST_SECONDS = 20L
        const val FINAL_SECONDS = 60L
        private const val DEFAULT_RADIUS = 30
        private const val DEFAULT_MAX_PLAYERS = 15
        private const val DEFAULT_COOLDOWN_MINUTES = 10
        private const val SECONDS_PER_MINUTE = 60

        /** `reporter_discord_id` of a rejected report without a valid Discord ID. */
        private const val NO_REPORTER = 0L
        private const val TICKET_NUMBER_DIGITS = 4
        private const val REJECT_REASON_MAX = 255
        private const val HTTP_OK = 200
        private val ACCEPTED = listOf(IngameReportStatus.TICKET, IngameReportStatus.SAVED)
    }
}
