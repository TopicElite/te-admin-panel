package de.topicelite.admin_panel.driver.controllers.api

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
 * `/report` aus dem Spiel — gerufen von te_bridge (`reportCreate`, `reportScreenshot`,
 * `fetchReportConfig`), **direkt** und nicht über die Ereignis-Warteschlange (Bilder gehören nicht
 * in den KVP). Auth: Signatur der Bridge + Quell-IP (alles unter `/api/fivem/`, `FiveMApiKeyFilterService`).
 * Tiefe: `docs/handbook/discord.md#reports`.
 */
@RestController
@RequestMapping("/api/fivem/report")
class IngameReportApiController(
    private val ingameReportService: IngameReportService,
) {
    private val logger = logger()

    @GetMapping("/config")
    fun config(): ResponseEntity<ApiResponse<IngameReportFiveMConfig>> =
        ResponseEntity.ok(ApiResponse(success = true, data = ingameReportService.fiveMConfig()))

    /**
     * Legt den Report an. Antwortet immer `200`; `data.accepted` + `message` (Text für den Melder)
     * sagen, ob er angenommen wurde. Ein Fehler wird nie 5xx, sonst stünde der Spieler ohne Text da.
     */
    @PostMapping("/create")
    fun create(@RequestBody req: IngameReportCreateRequest): ResponseEntity<ApiResponse<IngameReportCreateResult>> {
        val result = try {
            ingameReportService.create(req)
        } catch (e: Exception) {
            logger.error("Report from {} ({}) failed", req.reporterDiscordId, req.reporterServerId, e)
            IngameReportCreateResult(false, "Der Report ließ sich gerade nicht erstellen. Melde dich bitte über ein Discord-Ticket.")
        }
        return ResponseEntity.ok(ApiResponse(success = result.accepted, message = result.message, data = result))
    }

    /** Ein Screenshot (oder sein Fehlschlag) eines erfassten Spielers. Status-Codes nur fürs FiveM-Log. */
    @PostMapping("/{reportId}/screenshot")
    fun screenshot(@PathVariable reportId: Long, @RequestBody req: IngameReportScreenshotRequest): ResponseEntity<ApiResponse<Unit>> {
        val result = try {
            ingameReportService.receiveScreenshot(reportId, req)
        } catch (e: Exception) {
            logger.error("Report #{}: image from {} not accepted", reportId, req.serverId, e)
            IngameReportService.ShotResult(400, e.message ?: "Fehler")
        }
        return ResponseEntity.status(result.status).body(ApiResponse(success = result.status == 200, message = result.message))
    }
}
