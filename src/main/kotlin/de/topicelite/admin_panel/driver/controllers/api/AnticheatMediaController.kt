package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.entities.AnticheatMedia
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.models.ApiResponse
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.time.SystemTime
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

private typealias Answer = ResponseEntity<ApiResponse<Map<String, Any>>>

/** Anticheat screenshots and videos of a player: request them from the game server, list and delete them. */
@RestController
@RequestMapping("/api/anticheat")
class AnticheatMediaController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val userService: UserService,
    private val fiveMUserService: FiveMUserService,
    private val fiveMApiService: FiveMApiService
) {
    companion object {
        private const val MIN_VIDEO_SECONDS = 5
        private const val MAX_VIDEO_SECONDS = 120

        /** Wall clock of the system time zone; the page prints it in the pattern of the language (`docs/development.md#times`). */
        private const val CAPTURED_AT_PATTERN = "yyyy-MM-dd'T'HH:mm:ss"
    }

    @Transactional
    @PostMapping("/{discordId}/screenshot")
    fun triggerScreenshot(
        authentication: Authentication,
        @PathVariable discordId: Long
    ): ResponseEntity<ApiResponse<Map<String, Any>>> {
        if (!allowed(authentication)) return denied()
        val fiveMUser = fiveMUserOf(discordId)
        val currentCount = fiveMUser?.anticheatScreenshots?.size ?: 0
        val success = DiscordId.orNull(discordId)?.let { fiveMApiService.postAnticheatScreenshot(fiveMUser?.activeId, it) } ?: false
        return requested(success, "Screenshot wurde angefordert", currentCount)
    }

    @Transactional
    @PostMapping("/{discordId}/video")
    fun triggerVideo(
        authentication: Authentication,
        @PathVariable discordId: Long,
        @RequestParam(defaultValue = "30") duration: Int
    ): ResponseEntity<ApiResponse<Map<String, Any>>> {
        if (!allowed(authentication)) return denied()
        val fiveMUser = fiveMUserOf(discordId)
        val currentCount = fiveMUser?.anticheatVideos?.size ?: 0
        val clampedDuration = duration.coerceIn(MIN_VIDEO_SECONDS, MAX_VIDEO_SECONDS)
        val success = DiscordId.orNull(discordId)?.let { fiveMApiService.postAnticheatVideo(fiveMUser?.activeId, it, clampedDuration) } ?: false
        return requested(success, "Video-Aufnahme wurde angefordert (${clampedDuration}s)", currentCount)
    }

    @Transactional
    @GetMapping("/{discordId}/media")
    fun getMedia(
        authentication: Authentication,
        @PathVariable discordId: Long
    ): ResponseEntity<ApiResponse<Map<String, Any>>> {
        if (!allowed(authentication)) return denied()
        val user = userOf(discordId)
            ?: return ResponseEntity.ok(ApiResponse(success = false, message = "User nicht gefunden"))
        val fiveMUser = user.fiveMUser
            ?: return ResponseEntity.ok(ApiResponse(success = true, data = mediaOf(emptyList(), emptyList())))
        return ResponseEntity.ok(ApiResponse(success = true, data = mediaOf(fiveMUser.anticheatScreenshots, fiveMUser.anticheatVideos)))
    }

    @Transactional
    @DeleteMapping("/{discordId}/screenshot")
    fun deleteScreenshot(
        authentication: Authentication,
        @PathVariable discordId: Long,
        @RequestParam url: String
    ): ResponseEntity<ApiResponse<Map<String, Any>>> =
        removeMedia(authentication, discordId, "Screenshot gelöscht") { fiveMUserService.removeScreenshot(it, url) }

    @Transactional
    @DeleteMapping("/{discordId}/video")
    fun deleteVideo(
        authentication: Authentication,
        @PathVariable discordId: Long,
        @RequestParam url: String
    ): ResponseEntity<ApiResponse<Map<String, Any>>> =
        removeMedia(authentication, discordId, "Video gelöscht") { fiveMUserService.removeVideo(it, url) }

    private fun removeMedia(authentication: Authentication, discordId: Long, done: String, remove: (FiveMUser) -> Unit): Answer {
        if (!allowed(authentication)) return denied()
        val user = userOf(discordId)
            ?: return ResponseEntity.ok(ApiResponse(success = false, message = "User nicht gefunden"))
        val fiveMUser = user.fiveMUser
            ?: return ResponseEntity.ok(ApiResponse(success = false, message = "FiveMUser nicht gefunden"))
        remove(fiveMUser)
        return ResponseEntity.ok(ApiResponse(success = true, message = done))
    }

    private fun allowed(authentication: Authentication): Boolean =
        discordOAuth2Service.getWebUser(authentication).permissions.canTriggerAnticheatMedia

    private fun denied(): Answer = ResponseEntity.status(403).body(ApiResponse(success = false, message = "Keine Berechtigung"))

    private fun fiveMUserOf(discordId: Long): FiveMUser? = userOf(discordId)?.fiveMUser

    /** `null` for an unknown player and for a number that is no account id. */
    private fun userOf(discordId: Long): User? = DiscordId.orNull(discordId)?.let(userService::getUserByDiscordIdLong)

    private fun requested(success: Boolean, message: String, currentCount: Int): Answer =
        ResponseEntity.ok(
            ApiResponse(
                success = success,
                message = if (success) message else "FiveM Server nicht erreichbar",
                data = mapOf("currentCount" to currentCount)
            )
        )

    private fun mediaOf(screenshots: List<AnticheatMedia>, videos: List<AnticheatMedia>): Map<String, Any> = mapOf(
        "screenshotCount" to screenshots.size,
        "videoCount" to videos.size,
        "screenshots" to screenshots.map(::mediaDto),
        "videos" to videos.map(::mediaDto)
    )

    private fun mediaDto(media: AnticheatMedia) =
        mapOf("url" to media.url, "capturedAt" to SystemTime.format(media.capturedAt, CAPTURED_AT_PATTERN))
}
