package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping

@Controller
class LiveMapController(
    private val discordOAuth2Service: DiscordOAuth2Service,
) {

    @GetMapping("/livemap")
    fun getLiveMap(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewLiveMap) {
            return NO_PERMISSION
        }
        model.addAttribute("user", webUser)

        return "livemap/index"
    }
}
