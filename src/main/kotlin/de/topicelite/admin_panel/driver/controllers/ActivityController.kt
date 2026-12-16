package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.models.ActivityFiveMItem
import de.topicelite.admin_panel.services.dashboard.ActivitySseService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterEventService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

@Controller
class ActivityController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMUserService: FiveMUserService,
    private val fiveMCharacterEventService: FiveMCharacterEventService,
    private val activitySseService: ActivitySseService
) {

    @GetMapping("/activity/fivem/player")
    fun getFiveMPlayerActivity(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMPlayerActivity) { return "redirect:/dashboard?noPermissionFiveMPlayerActivity" }

        model.addAttribute("webUser", webUser)

        val fiveMUserEvents = fiveMUserService.getAllFiveMUserEventsByTimeStampAfter(utcNow().minusHours(8))
        val fiveMCharacterEvents = fiveMCharacterEventService.getByTimestampAfter(utcNow().minusHours(8))

        val activities = mutableListOf<ActivityFiveMItem>()
        fiveMUserEvents.forEach { event ->
            try { activities.add(ActivityFiveMItem.fromFiveMUserEvent(event)) } catch (_: NullPointerException) {}
        }
        fiveMCharacterEvents.forEach { event ->
            try { activities.add(ActivityFiveMItem.fromFiveMCharacterEvent(event)) } catch (_: NullPointerException) {}
        }
        activities.sortByDescending { it.timeStamp }
        model.addAttribute("activities", activities)

        return "activity/fivem-player"
    }

    @ResponseBody
    @GetMapping("/activity/fivem/player/sse", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun activitySse(authentication: Authentication): SseEmitter {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMPlayerActivity) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return activitySseService.subscribe()
    }

    @GetMapping("/activity/user")
    fun getUserActivity(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUserSanctionsActivity) { return "redirect:/dashboard?noPermissionUserSanctionsActivity" }

        model.addAttribute("webUser", webUser)

        return "activity/user"
    }

}