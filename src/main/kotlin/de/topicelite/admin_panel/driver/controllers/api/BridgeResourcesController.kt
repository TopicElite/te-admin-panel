package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.ResourceUpdates
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.gameserver.serverKey
import de.topicelite.admin_panel.models.ApiResponse
import de.topicelite.admin_panel.services.fivem.FiveMApiEventService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * The started resources of the main server, sent by te_bridge after a resource starts or stops (bundled,
 * `te_bridge/server/status/running.lua`) through its event queue. Same list as in the health answer of the connection
 * test; the schema mapping picks its profiles by it (`docs/game-database.md`). Signed by the bridge
 * (everything below `/api/fivem/`); the filter only lets the main server through, so the list belongs to it.
 */
@RestController
@RequestMapping("/api/fivem/server")
class BridgeResourcesController(
    private val primary: PrimaryServer,
    private val servers: GameServerService,
    private val events: FiveMApiEventService,
) {
    @PostMapping("/resources")
    fun resources(@RequestBody body: Map<String, Any?>): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val list = RunningResources.fromHealth(body["resources"])
            ?: return ResponseEntity.badRequest().body(ApiResponse(success = false, message = "resources fehlt"))
        val server = primary.main()
            ?: return ResponseEntity.ok(ApiResponse(success = false, message = "Kein Hauptserver eingerichtet"))
        val time = events.eventTime((body["occurredAt"] as? Number)?.toLong())
        events.once(body["eventId"]?.toString(), "SERVER_RESOURCES", time) {
            servers.recordResources(server.serverKey, list)
            // Only when sent: this event may come from a bridge that reports updates in the health answer alone
            val updates = ResourceUpdates.fromHealth(body["updates"])
            if (updates != null) servers.recordResourceUpdates(server.serverKey, updates)
        }
            ?: return ResponseEntity.ok(ApiResponse(success = true, message = "Ereignis bereits verarbeitet"))
        return ResponseEntity.ok(ApiResponse(success = true, message = "${list.size} Resources"))
    }
}
