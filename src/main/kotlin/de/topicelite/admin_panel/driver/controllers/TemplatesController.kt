package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.services.EmbedBuilderService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/templates")
class TemplatesController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val embedBuilderService: EmbedBuilderService,
) {
    @GetMapping("/embed")
    fun embedTemplatesPage(authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageEmbedTemplates && !webUser.administrator) {
            return NO_PERMISSION
        }
        model.addAttribute("webUser", webUser)
        model.addAttribute("templates", embedBuilderService.getAllTemplates())
        model.addAttribute("guildChannels", embedBuilderService.getGuildTextChannels())
        return "embed/templates"
    }
}
