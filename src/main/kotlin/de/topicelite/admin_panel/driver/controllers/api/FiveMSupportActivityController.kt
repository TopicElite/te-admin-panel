package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.services.fivem.BridgeRoute
import de.topicelite.admin_panel.services.fivem.BridgeRouteKind
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.driver.controllers.api.FiveMApiResponses.alreadyProcessed
import de.topicelite.admin_panel.models.ApiResponse
import de.topicelite.admin_panel.services.database.ImmigrationService
import de.topicelite.admin_panel.services.database.StaffDutyService
import de.topicelite.admin_panel.services.fivem.FiveMApiEventService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * Times for the support activity from the game server: the duty mode of te_staff and, separately, the
 * immigration service with its admissions (`docs/handbook/team.md#support-activity`, never merge the two).
 * Signed by the bridge; everything but the old `GET /staff/duty` comes from the event queue of te_bridge.
 */
@RestController
@RequestMapping("/api/fivem")
class FiveMSupportActivityController(
    private val immigrationService: ImmigrationService,
    private val staffDutyService: StaffDutyService,
    private val fiveMApiEventService: FiveMApiEventService,
) {

    /** One admission, reported by te_bridge (`immigrationCompleted` or a provider in `custom/`). */
    data class ImmigrationCompletedRequest(
        val officerDiscordId: String,
        val character: String = "",
        val characterName: String = "",
        val license: String = "",
        val note: String = "",
        /** `panel` | `ingame` */
        val source: String? = null,
        val occurredAt: Long? = null,
        val eventId: String? = null,
    )

    /** Comma-separated Discord IDs, not an array: Lua encodes an empty table as `{}`. */
    data class DutyListRequest(
        val discordIds: String = "",
        val occurredAt: Long? = null,
        val eventId: String? = null,
    ) {
        fun ids() = discordIds.split(",").mapNotNull { it.trim().toLongOrNull()?.let(DiscordId::orNull) }
    }

    data class StaffDutyEvent(
        val discordId: String,
        val active: Boolean,
        val occurredAt: Long? = null,
        val eventId: String? = null,
    )

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/staff/duty")
    fun staffDutyEvent(@RequestBody request: StaffDutyEvent): ResponseEntity<ApiResponse<Unit>> {
        val discordId = BridgeDiscordIds.parse(request.discordId)
            ?: return ResponseEntity.badRequest().body(ApiResponse(success = false, message = "Invalid discordId: ${request.discordId}"))
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        fiveMApiEventService.once(request.eventId, if (request.active) "STAFF_DUTY_ON" else "STAFF_DUTY_OFF", time) {
            if (request.active) staffDutyService.dutyStart(discordId, time.timestamp)
            else staffDutyService.dutyEnd(discordId, time.timestamp)
        }
        return ResponseEntity.ok(ApiResponse(success = true))
    }

    /** Without a time, for te_bridge before the event queue; remove once no server sends it. */
    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @GetMapping("/staff/duty")
    fun staffDuty(
        @RequestParam discordId: Long,
        @RequestParam active: Boolean
    ): ResponseEntity<ApiResponse<Unit>> {
        val id = DiscordId.orNull(discordId) ?: return ResponseEntity.ok(ApiResponse(success = true))
        if (active) staffDutyService.dutyStart(id)
        else staffDutyService.dutyEnd(id)
        return ResponseEntity.ok(ApiResponse(success = true))
    }

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/staff/duty/sync")
    fun staffDutySync(@RequestBody request: DutyListRequest): ResponseEntity<ApiResponse<Unit>> {
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        fiveMApiEventService.once(request.eventId, "STAFF_DUTY_SYNC", time) {
            staffDutyService.syncDuty(request.ids(), time.timestamp)
        }
        return ResponseEntity.ok(ApiResponse(success = true))
    }

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/immigration/duty")
    fun immigrationDuty(@RequestBody request: DutyListRequest): ResponseEntity<ApiResponse<Unit>> {
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        fiveMApiEventService.once(request.eventId, "IMMIGRATION_DUTY", time) {
            immigrationService.syncDuty(request.ids(), time.timestamp)
        }
        return ResponseEntity.ok(ApiResponse(success = true))
    }

    /**
     * A 400 makes the queue drop the event: without an officer the admission belongs to nobody. Errors are
     * not caught, so they come back as 500 and the queue repeats.
     */
    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/immigration/completed")
    fun immigrationCompleted(@RequestBody request: ImmigrationCompletedRequest): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val officerDiscordId = BridgeDiscordIds.parse(request.officerDiscordId)
            ?: return ResponseEntity.badRequest().body(ApiResponse(success = false, message = "Invalid officerDiscordId: ${request.officerDiscordId}"))

        val time = fiveMApiEventService.eventTime(request.occurredAt)
        fiveMApiEventService.once(request.eventId, "IMMIGRATION_COMPLETED", time) {
            immigrationService.recordAdmission(
                officerDiscordId = officerDiscordId,
                character = request.character,
                characterName = request.characterName,
                license = request.license,
                note = request.note,
                source = request.source ?: "ingame",
                at = time.timestamp,
            )
        } ?: return alreadyProcessed()
        return ResponseEntity.ok(ApiResponse(success = true, message = "Einreise geloggt"))
    }
}
