package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.FivemGroupConfigService
import de.topicelite.admin_panel.services.settings.UserAcePermissionService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping

@Controller
class FivemRightsOverviewController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val userFivemGroupService: UserFivemGroupService,
    private val userAcePermissionService: UserAcePermissionService,
    private val fivemGroupConfigService: FivemGroupConfigService,
) {
    @GetMapping("/admin/fivem-rights")
    fun view(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION

        val allGroups = userFivemGroupService.getAll()
            .sortedWith(compareBy({ it.fivemGroup.displayName }, { it.user.username }))

        val allAces = userAcePermissionService.getAll()
            .sortedWith(compareBy({ it.ace }, { it.user.username }))

        val allGroupTypes = fivemGroupConfigService.getAllGroups()

        model.addAttribute("webUser", webUser)
        model.addAttribute("allGroups", allGroups)
        model.addAttribute("allAces", allAces)
        model.addAttribute("allGroupTypes", allGroupTypes)
        return "admin/fivem-rights"
    }
}
