package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.driver.controllers.disableProxyBuffering
import de.topicelite.admin_panel.services.livemap.LiveMapSseService
import de.topicelite.admin_panel.services.livemap.MapLocation
import de.topicelite.admin_panel.services.livemap.MapLocations
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

@RestController
@RequestMapping("/api/livemap")
class LiveMapApiController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val liveMapSseService: LiveMapSseService,
    private val settings: de.topicelite.admin_panel.settings.SettingsService,
) {

    /** Live-Positionen der Spieler als SSE-Strom. */
    @GetMapping("/sse", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun subscribe(authentication: Authentication, response: HttpServletResponse): SseEmitter {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewLiveMap) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }
        response.disableProxyBuffering()
        return liveMapSseService.subscribe()
    }

    // Benannte Orte aus der Einstellung livemap.locations — einmalig beim Seitenaufruf geladen, kein Push nötig
    @GetMapping("/locations")
    fun getLocations(authentication: Authentication): ResponseEntity<List<MapLocation>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewLiveMap) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }
        return ResponseEntity.ok(MapLocations.parseAll(settings.get(de.topicelite.admin_panel.settings.HouseRuleSettings.MAP_LOCATIONS)))
    }
}
