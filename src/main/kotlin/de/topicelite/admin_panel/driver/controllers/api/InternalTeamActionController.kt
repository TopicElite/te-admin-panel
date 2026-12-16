package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.models.ApiResponse
import de.topicelite.admin_panel.services.fivem.FiveMApiKeyFilterService
import de.topicelite.admin_panel.teamlog.TeamActionReport
import de.topicelite.admin_panel.teamlog.TeamActionService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Team actions from the game (te_bridge, export `log` with `options.team`), delivered by the event queue of
 * te_bridge with `occurredAt`/`eventId`. Stored in `team_action` with the server whose bridge signed the request.
 */
@RestController
@RequestMapping("/api/internal/admin")
class InternalTeamActionController(private val service: TeamActionService) {

    @PostMapping("/team-action")
    fun record(
        @RequestBody report: TeamActionReport,
        @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ATTRIBUTE, required = false) serverKey: String?,
    ): ResponseEntity<ApiResponse<Map<String, Any>>> =
        if (service.record(report, serverKey)) FiveMApiResponses.succeeded("Stored") else FiveMApiResponses.alreadyProcessed()
}
