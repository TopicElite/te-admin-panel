package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.IngameReport
import de.topicelite.admin_panel.entities.IngameReportBlock
import de.topicelite.admin_panel.entities.IngameReportPlayer
import de.topicelite.admin_panel.entities.IngameReportShot
import de.topicelite.admin_panel.entities.IngameReportStatus
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.repositories.IngameReportBlockRepository
import de.topicelite.admin_panel.repositories.IngameReportPlayerRepository
import de.topicelite.admin_panel.repositories.IngameReportRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.report.IngameReportService
import de.topicelite.admin_panel.services.report.IngameReportTexts
import de.topicelite.admin_panel.utils.logger
import org.springframework.core.io.FileSystemResource
import org.springframework.core.io.Resource
import org.springframework.data.domain.PageRequest
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Panel page of in-game reports (`/activity/reports`, right `canViewIngameReports`):
 * list, detail with player list and images, report bans (`canBlockReports`). An instance that does not
 * send to Discord opens no ticket — there this page is the only view. Details: `docs/handbook/discord.md#reports`.
 */
@Controller
class IngameReportController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val reportRepository: IngameReportRepository,
    private val playerRepository: IngameReportPlayerRepository,
    private val blockRepository: IngameReportBlockRepository,
    private val ingameReportService: IngameReportService,
    private val userService: UserService,
    private val messages: PanelMessages,
) {
    private val logger = logger()

    data class Row(val report: IngameReport, val reporterName: String, val playerCount: Int, val shotCount: Int)

    @GetMapping("/activity/reports")
    fun list(
        authentication: Authentication,
        model: Model,
        @RequestParam(defaultValue = "") status: String,
        @RequestParam(required = false) discordId: Long?,
        @RequestParam(defaultValue = "0") page: Int,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewIngameReports && !webUser.permissions.canBlockReports) return NO_PERMISSION

        val pageable = PageRequest.of(page.coerceAtLeast(0), PAGE_SIZE)
        val result = when {
            discordId != null -> reportRepository.findAllByReporterDiscordIdOrderByCreatedAtDesc(discordId, pageable)
            status in STATUSES -> reportRepository.findAllByStatusOrderByCreatedAtDesc(status, pageable)
            else -> reportRepository.findAllByOrderByCreatedAtDesc(pageable)
        }
        val rows = result.content.map { r ->
            val players = playerRepository.findAllByReportId(r.id!!)
            Row(r, reporterName(r, players), players.size, players.count { it.screenshotStatus == IngameReportShot.OK })
        }
        model.addAttribute("webUser", webUser)
        model.addAttribute("rows", rows)
        model.addAttribute("page", result)
        model.addAttribute("status", status)
        model.addAttribute("discordId", discordId)
        model.addAttribute("blocks", if (webUser.permissions.canBlockReports || webUser.permissions.canViewIngameReports) blockRepository.findAllByOrderByBlockedAtDesc() else emptyList())
        model.addAttribute("canView", webUser.permissions.canViewIngameReports)
        model.addAttribute("canBlock", webUser.permissions.canBlockReports)
        return "activity/reports"
    }

    @GetMapping("/activity/reports/{id}")
    fun detail(@PathVariable id: Long, authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewIngameReports) return NO_PERMISSION
        val report = reportRepository.findById(id).orElse(null) ?: return "redirect:/activity/reports?notFound"
        val players = playerRepository.findAllByReportId(id).sortedWith(compareByDescending<IngameReportPlayer> { it.reporter }.thenBy { it.distance })
        model.addAttribute("webUser", webUser)
        model.addAttribute("report", report)
        model.addAttribute("players", players)
        model.addAttribute("reporterName", reporterName(report, players))
        model.addAttribute("block", blockRepository.findByDiscordId(report.reporterDiscordId))
        model.addAttribute("canBlock", webUser.permissions.canBlockReports)
        model.addAttribute("discordNames", players.mapNotNull { p -> p.discordId?.let { it to (DiscordId.orNull(it)?.let(userService::getUserByDiscordIdLong)?.username ?: "") } }.toMap())
        model.addAttribute("texts", IngameReportTexts)
        return "activity/report-detail"
    }

    /** A screenshot. Only with the right, only from the image folder (the path comes from the DB, never from the request). */
    @GetMapping("/activity/reports/{id}/image/{playerId}")
    fun image(@PathVariable id: Long, @PathVariable playerId: Long, authentication: Authentication): ResponseEntity<Resource> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewIngameReports) return ResponseEntity.status(403).build()
        val player = playerRepository.findById(playerId).orElse(null)
        if (player == null || player.report?.id != id || player.screenshotPath == null) return ResponseEntity.notFound().build()
        val path = Paths.get(player.screenshotPath!!).toAbsolutePath().normalize()
        if (!path.startsWith(ingameReportService.imageRoot.normalize()) || !Files.isRegularFile(path)) return ResponseEntity.notFound().build()
        val type = when (path.fileName.toString().substringAfterLast('.')) {
            "png" -> MediaType.IMAGE_PNG
            "webp" -> MediaType.parseMediaType("image/webp")
            else -> MediaType.IMAGE_JPEG
        }
        return ResponseEntity.ok()
            .contentType(type)
            .cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options", "nosniff")
            .body(FileSystemResource(path))
    }

    @PostMapping("/activity/reports/ban")
    fun block(
        authentication: Authentication,
        @RequestParam discordId: Long,
        @RequestParam(defaultValue = "") reason: String,
        @RequestParam(defaultValue = "/activity/reports") back: String,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canBlockReports) return NO_PERMISSION
        val target = safeBack(back)
        val text = reason.trim().take(500)
        if (text.length < 3) {
            redirectAttributes.addFlashAttribute("error", messages.get("activity.reports.block.reason-missing"))
            return "redirect:$target"
        }
        if (blockRepository.findByDiscordId(discordId) != null) {
            redirectAttributes.addFlashAttribute("error", messages.get("activity.reports.block.exists"))
            return "redirect:$target"
        }
        blockRepository.save(IngameReportBlock(
            discordId = discordId, reason = text,
            blockedByName = webUser.user.username, blockedByDiscordId = webUser.user.discordIdLong,
            blockedAt = utcNow(),
        ))
        logger.info("Report ban for {} by {}: {}", discordId, webUser.user.username, text)
        redirectAttributes.addFlashAttribute("success", messages.get("activity.reports.block.saved"))
        return "redirect:$target"
    }

    @PostMapping("/activity/reports/ban/{discordId}/revoke")
    fun unblock(
        authentication: Authentication,
        @PathVariable discordId: Long,
        @RequestParam(defaultValue = "/activity/reports") back: String,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canBlockReports) return NO_PERMISSION
        blockRepository.findByDiscordId(discordId)?.let {
            blockRepository.delete(it)
            logger.info("Report ban for {} lifted by {}", discordId, webUser.user.username)
        }
        redirectAttributes.addFlashAttribute("success", messages.get("activity.reports.block.revoked"))
        return "redirect:${safeBack(back)}"
    }

    private fun reporterName(report: IngameReport, players: List<IngameReportPlayer>): String =
        players.firstOrNull { it.reporter }?.let { it.charName.ifBlank { it.fivemName } }
            ?: DiscordId.orNull(report.reporterDiscordId)?.let(userService::getUserByDiscordIdLong)?.username
            ?: report.reporterDiscordId.toString()

    /** Only paths within the panel (no `//host`, no scheme) — otherwise this would be an open redirect. */
    private fun safeBack(back: String): String =
        if (back.startsWith("/") && !back.startsWith("//") && !back.contains("\\") && !back.contains("://")) back else "/activity/reports"

    companion object {
        const val PAGE_SIZE = 30
        val STATUSES = setOf(IngameReportStatus.TICKET, IngameReportStatus.SAVED, IngameReportStatus.TICKET_FAILED, IngameReportStatus.REJECTED)
    }
}
