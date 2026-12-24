package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.services.fivem.BridgeRoute
import de.topicelite.admin_panel.services.fivem.BridgeRouteKind
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.driver.controllers.api.FiveMApiResponses.alreadyProcessed
import de.topicelite.admin_panel.driver.controllers.api.FiveMApiResponses.failed
import de.topicelite.admin_panel.driver.controllers.api.FiveMApiResponses.succeeded
import de.topicelite.admin_panel.entities.SecurityWhitelist
import de.topicelite.admin_panel.models.AnticheatBanEvent
import de.topicelite.admin_panel.models.AnticheatMediaCallback
import de.topicelite.admin_panel.models.ApiResponse
import de.topicelite.admin_panel.models.SecurityWhitelistImportRequest
import de.topicelite.admin_panel.models.TxAdminBanEvent
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.fivem.FiveMApiEventService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.time.SystemTime
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Bans, anticheat media and security whitelist imports from the game server, all from the event queue of
 * te_bridge (`occurredAt` + `eventId` through [FiveMApiEventService.once]). Signed by the bridge.
 */
@RestController
@RequestMapping("/api/fivem")
class FiveMSecurityEventController(
    private val userService: UserService,
    private val fiveMUserService: FiveMUserService,
    private val userBanService: UserBanService,
    private val userTempBanService: UserTempBanService,
    private val securityWhitelistRepository: SecurityWhitelistRepository,
    private val fiveMApiEventService: FiveMApiEventService,
) {

    private val logger = LoggerFactory.getLogger(FiveMApiController::class.java)

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("txAdmin/banEvent")
    fun postTxAdminBanEvent(@RequestBody request: TxAdminBanEvent): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        val success = fiveMApiEventService.once(request.eventId, "TXADMIN_BAN", time) {
            if (request.expiration == null)
                userBanService.saveAPITxAdminBan(request, time.timestamp, !time.live)
            else
                userTempBanService.saveAPITxAdminTempBan(request, time.timestamp, !time.live)
        } ?: return alreadyProcessed()
        return banRecorded(success)
    }

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("anticheat/banEvent")
    fun postAntiCheatBanEvent(@RequestBody request: AnticheatBanEvent): ResponseEntity<ApiResponse<Map<String, Any>>> {
        logger.info("Anticheat BanEvent received: banId=${request.banId}, correlationId=${request.correlationId}, discordId=${request.data.discord}, reason=${request.data.reason}")

        val time = fiveMApiEventService.eventTime(request.occurredAt)
        val success = fiveMApiEventService.once(request.eventId, "ANTICHEAT_BAN", time) {
            userBanService.saveAPIAntiCheatBan(request, time.timestamp, !time.live)
        } ?: return alreadyProcessed()
        if (!success)
            logger.warn("Anticheat BanEvent could NOT be matched: banId=${request.banId}, correlationId=${request.correlationId}, discordId=${request.data.discord}")
        return banRecorded(success)
    }

    private fun banRecorded(success: Boolean): ResponseEntity<ApiResponse<Map<String, Any>>> =
        if (success) succeeded("Player Ban added", mapOf("logged" to true))
        else failed("User Not Found", mapOf("logged" to true))

    /** Idempotent: a player who already has a security whitelist entry is skipped. */
    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("/security/whitelist/import")
    fun importSecurityWhitelist(@RequestBody request: SecurityWhitelistImportRequest): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        return fiveMApiEventService.once(request.eventId, "WHITELIST_IMPORT", time) {
            importSecurityWhitelist(request, time.timestamp)
        } ?: alreadyProcessed()
    }

    private fun importSecurityWhitelist(request: SecurityWhitelistImportRequest, at: LocalDateTime): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val discordIdLong = request.discordId.replace("discord:", "").toLongOrNull()
            ?: return failed("Invalid Discord ID: ${request.discordId}")
        val user = DiscordId.orNull(discordIdLong)?.let { userService.checkUserAndCreateByDiscordIdLong(it) }
            ?: return failed("User could not be found or created for Discord ID: $discordIdLong")
        if (securityWhitelistRepository.existsByUser(user)) {
            return succeeded("SecurityWhitelist already exists", mapOf("skipped" to true))
        }

        securityWhitelistRepository.save(
            SecurityWhitelist(
                user = user,
                reason = request.reason,
                whitelistedBy = userService.checkAndGetSelfUser(),
                whitelistedAt = whitelistDate(request.whitelistDate) ?: at,
                bypassAccountAge = false,
                bypassCheaterStats = true
            )
        )
        return succeeded("SecurityWhitelist created", mapOf("created" to true, "discordId" to discordIdLong))
    }

    /** `yyyy-MM-dd` as the start of that day; unreadable or missing → `null`. */
    private fun whitelistDate(raw: String?): LocalDateTime? =
        raw?.let { runCatching { SystemTime.startOfDayUtc(LocalDate.parse(it)) }.getOrNull() }

    @BridgeRoute(BridgeRouteKind.MAIN_SERVER)
    @PostMapping("anticheat/media")
    fun postAnticheatMedia(@RequestBody request: AnticheatMediaCallback): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val time = fiveMApiEventService.eventTime(request.occurredAt)
        return fiveMApiEventService.once(request.eventId, "ANTICHEAT_MEDIA", time) {
            anticheatMedia(request, time.timestamp)
        } ?: alreadyProcessed()
    }

    private fun anticheatMedia(request: AnticheatMediaCallback, at: LocalDateTime): ResponseEntity<ApiResponse<Map<String, Any>>> {
        val user = DiscordId.orNull(request.discordId)?.let(userService::getUserByDiscordIdLong)
            ?: return failed("User not found for Discord ID: ${request.discordId}")
        val fiveMUser = user.fiveMUser
            ?: return failed("FiveM user not found for Discord ID: ${request.discordId}")

        when (request.type) {
            "screenshot" -> fiveMUserService.addScreenshot(fiveMUser, request.url, at)
            "video" -> fiveMUserService.addVideo(fiveMUser, request.url, at)
            else -> return failed("Invalid type: ${request.type}")
        }
        return succeeded(
            "Anticheat ${request.type} URL saved",
            mapOf("discordId" to request.discordId, "type" to request.type, "url" to request.url)
        )
    }
}
