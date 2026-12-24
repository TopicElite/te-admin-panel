package de.topicelite.admin_panel.driver.controllers.api

import org.springframework.web.bind.annotation.RequestAttribute
import de.topicelite.admin_panel.services.fivem.FiveMApiKeyFilterService
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.services.fivem.BridgeRoute
import de.topicelite.admin_panel.services.fivem.BridgeRouteKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameTextBundle
import de.topicelite.admin_panel.driver.controllers.api.FiveMApiResponses.alreadyProcessed
import de.topicelite.admin_panel.driver.controllers.api.FiveMApiResponses.failed
import de.topicelite.admin_panel.driver.controllers.api.FiveMApiResponses.succeeded
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.LicenseIds
import de.topicelite.admin_panel.gameschema.PlateSettings
import de.topicelite.admin_panel.inventory.images.ItemImages
import de.topicelite.admin_panel.models.ActivePlayerList
import de.topicelite.admin_panel.models.ApiResponse
import de.topicelite.admin_panel.models.CharacterEventJoin
import de.topicelite.admin_panel.models.CharacterEventLeave
import de.topicelite.admin_panel.models.MaintenanceKickFilterRequest
import de.topicelite.admin_panel.models.MaintenanceKickFilterResponse
import de.topicelite.admin_panel.models.PlayerConnectCheckResponse
import de.topicelite.admin_panel.models.PlayerConnectRequest
import de.topicelite.admin_panel.models.PlayerDrop
import de.topicelite.admin_panel.models.PlayerIds
import de.topicelite.admin_panel.models.PlayerPosition
import de.topicelite.admin_panel.services.dashboard.DashboardSseService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMApiEventService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterEventService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.fivem.PlayerConnectService
import de.topicelite.admin_panel.services.livemap.LiveMapEnrichmentService
import de.topicelite.admin_panel.services.livemap.LiveMapPositionService
import de.topicelite.admin_panel.services.livemap.LiveMapSseService
import de.topicelite.admin_panel.services.settings.MaintenanceService
import de.topicelite.admin_panel.settings.GameUiTheme
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Player and character events, the active player list, connect check, maintenance kick filter and live map
 * positions from the game server, plus the texts, item image base and game UI theme the bridge fetches. Signed by the bridge
 * (`FiveMApiKeyFilterService`). Bans and media: [FiveMSecurityEventController]; duty and immigration:
 * [FiveMSupportActivityController].
 */
@RestController
@RequestMapping("/api/fivem")
class FiveMApiController(
    private val userService: UserService,
    private val fiveMUserService: FiveMUserService,
    private val fiveMCharacterEventService: FiveMCharacterEventService,
    private val playerConnectService: PlayerConnectService,
    private val dashboardSseService: DashboardSseService,
    private val liveMapPositionService: LiveMapPositionService,
    private val liveMapSseService: LiveMapSseService,
    private val liveMapEnrichmentService: LiveMapEnrichmentService,
    private val maintenanceService: MaintenanceService,
    private val fiveMApiEventService: FiveMApiEventService,
    private val templates: DiscordTemplateService,
    private val itemImages: ItemImages,
    private val plateSettings: PlateSettings,
    private val settingsService: SettingsService,
) {

    private val logger = LoggerFactory.getLogger(FiveMApiController::class.java)

    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/server/health")
    fun healthCheck(): ResponseEntity<ApiResponse<Map<String, Any>>> =
        succeeded("API is running", mapOf("status" to "online", "version" to "1.0.0", "timestamp" to utcNow().toString()))

    /**
     * Texts te_staff fills itself (connect window, queue, kicks in the game), fetched at start and every
     * few minutes. Part of the core module: without it the connect window falls back to built-in texts.
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/server/game-texts")
    fun gameTexts(): ResponseEntity<GameTextBundle> = ResponseEntity.ok(templates.gameTextsForStaff())

    /**
     * Where te_staff loads item images in the game (Settings → Item images), fetched at start and every few
     * minutes. `base` ends in `/` (`https://…/` or `nui://ox_inventory/web/images/`); `null` = keep the default.
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/server/item-images")
    fun itemImageBase(): ResponseEntity<Map<String, String?>> = ResponseEntity.ok(mapOf("base" to itemImages.gameBase()))

    /**
     * The plate format for "Add to database" in te_staff (Settings → Servers → Database → Plates), fetched at start and
     * every few minutes: `pattern` (`@` letter, `#` digit, `*` either, anything else literal) and `maxLength`. Only
     * the main server's bridge is admitted, so these are its settings; without any, `@@@ ###` and 8.
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/server/plates")
    fun plateFormat(): ResponseEntity<Map<String, Any>> {
        val format = plateSettings.forPrimary().format
        return ResponseEntity.ok(mapOf("pattern" to format.pattern, "maxLength" to format.maxLength))
    }

    /**
     * Look of the in-game screens (Settings → Game UI), fetched by te_bridge at start, after every push
     * (`FiveMApiService.postUiThemeChanged`) and every 10 minutes as a safety net. Only the fields set in the panel;
     * `{}` when none, te_bridge then keeps its own values.
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @GetMapping("/server/ui-theme")
    fun uiTheme(): ResponseEntity<Map<String, Any>> = ResponseEntity.ok(GameUiTheme.toJson(settingsService))

    // Join, drop and character login/logout come from the event queue of te_bridge. Live effects (online
    // count) only for live events, not for ones delivered late.

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/player/join")
    fun onPlayerConnect(@RequestBody playerIds: PlayerIds): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val time = fiveMApiEventService.eventTime(playerIds.occurredAt)
        val found = fiveMApiEventService.once(playerIds.eventId, "PLAYER_JOIN", time) {
            userService.saveAPIPlayerJoinInformations(playerIds, time.timestamp, time.live)
        } ?: return alreadyProcessed()
        if (found && time.live) dashboardSseService.broadcastOnlineCount()
        return playerLookup(found)
    }

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/player/drop")
    fun onPlayerLeave(@RequestBody playerDrop: PlayerDrop): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val time = fiveMApiEventService.eventTime(playerDrop.occurredAt)
        val found = fiveMApiEventService.once(playerDrop.eventId, "PLAYER_DROP", time) {
            fiveMUserService.saveAPIPlayerDropInformation(playerDrop, time.timestamp, time.live)
        } ?: return alreadyProcessed()
        if (found && time.live) dashboardSseService.broadcastOnlineCount()
        return playerLookup(found)
    }

    private fun playerLookup(found: Boolean): ResponseEntity<ApiResponse<Map<String, Any>>> =
        if (found) succeeded("Player found") else failed("Player not found")

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/character/join")
    fun onCharacterJoin(@RequestBody request: CharacterEventJoin): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        return fiveMApiEventService.once(request.eventId, "CHAR_JOIN", time) {
            characterJoin(request, time)
        } ?: alreadyProcessed()
    }

    private fun characterJoin(request: CharacterEventJoin, time: FiveMApiEventService.EventTime): ResponseEntity<ApiResponse<Map<String, Any>>> {
        // Older bridges send no slot on servers without multicharacter; the character ID format knows it.
        val charId = request.charId?.takeIf { it > 0 }
            ?: fiveMUserService.slotOfCharacter(request.identifier)
        if (charId == null || request.identifier.isNullOrEmpty() || request.playerId == null || request.playerId == 0L || request.playerName == null) {
            return notLogged("Parameters missing")
        }
        val candidates = fiveMUserService.getByActiveId(request.playerId.toString())
        if (candidates.isEmpty()) return notLogged("FiveM user not found")
        val fiveMUser = singleActivePlayer(candidates, request.playerId, request.identifier)
            ?: return notLogged("FiveM user not found")

        fiveMUser.activeChar = request.identifier
        fiveMUserService.save(fiveMUser)
        val event = fiveMCharacterEventService.logCharacterJoin(fiveMUser, charId, request.playerName, request.playerId.toString(), time.timestamp, time.live)
        return succeeded(
            "Character Join geloggt",
            mapOf("logged" to true, "eventId" to (event.id ?: 0L), "charId" to charId, "timestamp" to event.timestamp.toString())
        )
    }

    /**
     * Server IDs are handed out again after a restart, so several players can still carry [playerId]. Those
     * whose licence does not own the character lose it; exactly one must remain.
     */
    private fun singleActivePlayer(candidates: List<FiveMUser>, playerId: Long, identifier: String): FiveMUser? {
        if (candidates.size == 1) return candidates.first()
        val license = CharacterId.parse(identifier)?.let(fiveMUserService::licenseHashOf)?.let { LicenseIds.PREFIX + it }
        candidates.forEach {
            if (license != null && !it.licenses1Ids.contains(license)) {
                it.activeId = null
                it.activeChar = null
                fiveMUserService.save(it)
            }
        }
        return fiveMUserService.getByActiveId(playerId.toString()).singleOrNull()
    }

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/character/leave")
    fun onCharacterLeave(@RequestBody request: CharacterEventLeave): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        return fiveMApiEventService.once(request.eventId, "CHAR_LEAVE", time) {
            characterLeave(request, time)
        } ?: alreadyProcessed()
    }

    private fun characterLeave(request: CharacterEventLeave, time: FiveMApiEventService.EventTime): ResponseEntity<ApiResponse<Map<String, Any>>> {
        if (request.playerId == null || request.playerId == 0L || request.playerName == null) {
            return notLogged("Parameters missing")
        }
        val players = fiveMUserService.getByActiveId(request.playerId.toString())
        if (players.isEmpty()) return notLogged("FiveM user not found")

        players.forEach { fiveMUser ->
            val charId = fiveMUserService.slotOfCharacter(fiveMUser.activeChar) ?: 0
            fiveMCharacterEventService.logCharacterLeave(fiveMUser, charId, request.playerName, request.playerId.toString(), time.timestamp, time.live)
            fiveMUser.activeChar = null
            fiveMUserService.save(fiveMUser)
        }
        return succeeded("Character leave logged", mapOf("logged" to true))
    }

    private fun notLogged(message: String): ResponseEntity<ApiResponse<Map<String, Any>>> =
        failed(message, mapOf("logged" to false))

    /** Whitelist, bans and ban evasion before a player may join. */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @PostMapping("/player/connect/check")
    fun checkPlayerConnect(@RequestBody request: PlayerConnectRequest, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<PlayerConnectCheckResponse> =
        ResponseEntity.ok(playerConnectService.checkPlayerConnect(request, server))

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/player/list")
    fun postPlayerList(@RequestBody request: List<ActivePlayerList>): ResponseEntity<ApiResponse<Map<String, Any>>> {
        fiveMUserService.syncActivePlayers(request)
        dashboardSseService.broadcastOnlineCount()
        return succeeded("Player list synchronised", mapOf("synced" to true, "playerCount" to request.size))
    }

    /**
     * Takes the Discord IDs of everyone online and returns those the maintenance kick removes: everyone
     * without a bypass role and without a personal release. Other servers have no maintenance mode: nobody.
     */
    @BridgeRoute(BridgeRouteKind.EVERY_SERVER)
    @PostMapping("/maintenance/kick-filter")
    fun postMaintenanceKickFilter(@RequestBody request: MaintenanceKickFilterRequest, @RequestAttribute(name = FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, required = false) server: GameServer?): ResponseEntity<MaintenanceKickFilterResponse> {
        if (server != null && !server.primaryServer) return ResponseEntity.ok(MaintenanceKickFilterResponse(emptyList()))
        val ids = request.discordIds.mapNotNull { BridgeDiscordIds.parse(it)?.value }
        val kick = maintenanceService.resolveKickCandidates(ids)
        logger.info("Maintenance kick filter: ${ids.size} online, ${kick.size} without clearance")
        return ResponseEntity.ok(MaintenanceKickFilterResponse(kick.map { it.toString() }))
    }

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/player/positions")
    fun postPlayerPositions(@RequestBody request: List<PlayerPosition>): ResponseEntity<ApiResponse<Map<String, Any>>> {
        liveMapPositionService.updateAll(request)
        liveMapSseService.broadcast(liveMapEnrichmentService.enrich(liveMapPositionService.getAll()))
        return succeeded("Positions updated", mapOf("count" to request.size))
    }
}
