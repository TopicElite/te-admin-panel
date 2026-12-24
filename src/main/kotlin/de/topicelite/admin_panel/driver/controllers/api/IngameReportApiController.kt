package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.services.fivem.BridgeRoute
import de.topicelite.admin_panel.services.fivem.BridgeRouteKind
import de.topicelite.admin_panel.models.ApiResponse
import de.topicelite.admin_panel.services.report.IngameReportCreateRequest
import de.topicelite.admin_panel.services.report.IngameReportCreateResult
import de.topicelite.admin_panel.services.report.IngameReportFiveMConfig
import de.topicelite.admin_panel.services.report.IngameReportScreenshotRequest
import de.topicelite.admin_panel.services.report.IngameReportService
import de.topicelite.admin_panel.utils.logger
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * `/report` from the game — called by te_bridge (`reportCreate`, `reportScreenshot`,
 * `fetchReportConfig`), **directly** and not via the event queue (images do not belong in the KVP).
 * Auth: bridge signature + source IP (everything under `/api/fivem/`, `FiveMApiKeyFilterService`).
 * Details: `docs/handbook/discord.md#reports`.
 */
@RestController
@RequestMapping("/api/fivem/report")
class IngameReportApiController(
    private val ingameReportService: IngameReportService,
    private val bot: BotTexts,
) {
    private val logger = logger()

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @GetMapping("/config")
    fun config(): ResponseEntity<ApiResponse<IngameReportFiveMConfig>> =
        ResponseEntity.ok(ApiResponse(success = true, data = ingameReportService.fiveMConfig()))

    /**
     * Creates the report. Always answers `200`; `data.accepted` + `message` (text for the reporter)
     * say whether it was accepted. An error never becomes 5xx, otherwise the player would get no text.
     */
    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/create")
    fun create(@RequestBody req: IngameReportCreateRequest): ResponseEntity<ApiResponse<IngameReportCreateResult>> {
        val result = try {
            ingameReportService.create(req)
        } catch (e: Exception) {
            logger.error("Report from {} ({}) failed", req.reporterDiscordId, req.reporterServerId, e)
            IngameReportCreateResult(false, bot.get("bot.reports.game.failed"))
        }
        return ResponseEntity.ok(ApiResponse(success = result.accepted, message = result.message, data = result))
    }

    /** A screenshot (or its failure) of a captured player. Status codes only matter for the FiveM log. */
    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/{reportId}/screenshot")
    fun screenshot(@PathVariable reportId: Long, @RequestBody req: IngameReportScreenshotRequest): ResponseEntity<ApiResponse<Unit>> {
        val result = try {
            ingameReportService.receiveScreenshot(reportId, req)
        } catch (e: Exception) {
            logger.error("Report #{}: image from {} not accepted", reportId, req.serverId, e)
            IngameReportService.ShotResult(400, e.message ?: "error")
        }
        return ResponseEntity.status(result.status).body(ApiResponse(success = result.status == 200, message = result.message))
    }
}
