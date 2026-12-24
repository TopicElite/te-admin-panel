package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.services.fivem.BridgeRoute
import de.topicelite.admin_panel.services.fivem.BridgeRouteKind
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.ResourceUpdates
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.gameserver.serverKey
import de.topicelite.admin_panel.models.ApiResponse
import de.topicelite.admin_panel.services.fivem.FiveMApiEventService
import de.topicelite.admin_panel.services.fivem.FiveMApiKeyFilterService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * The started resources of a server, sent by te_bridge after a resource starts or stops (bundled,
 * `te_bridge/server/status/running.lua`) through its event queue. Same list as in the health answer of the connection
 * test; the schema mapping picks its profiles by it (`docs/game-database.md`). Signed by the bridge
 * (everything below `/api/fivem/`); the list belongs to the server whose bridge key signed it.
 */
@RestController
@RequestMapping("/api/fivem/server")
class BridgeResourcesController(
    private val servers: GameServerService,
    private val events: FiveMApiEventService,
) {
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @PostMapping("/resources")
    fun resources(
        @RequestBody body: Map<String, Any?>,
        @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?,
    ): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val list = RunningResources.fromHealth(body["resources"])
            ?: return ResponseEntity.badRequest().body(ApiResponse(success = false, message = "resources fehlt"))
        server ?: return ResponseEntity.ok(ApiResponse(success = false, message = "Kein Server"))
        val time = events.eventTime((body["occurredAt"] as? Number)?.toLong())
        events.once(body["eventId"]?.toString(), "SERVER_RESOURCES", time) {
            servers.recordResources(server.serverKey, list)
            // Only when sent: this event may come from a bridge that reports updates in the health answer alone
            val updates = ResourceUpdates.fromHealth(body["updates"])
            if (updates != null) servers.recordResourceUpdates(server.serverKey, updates)
        }
            ?: return ResponseEntity.ok(ApiResponse(success = true, message = "Event already processed"))
        return ResponseEntity.ok(ApiResponse(success = true, message = "${list.size} Resources"))
    }
}
