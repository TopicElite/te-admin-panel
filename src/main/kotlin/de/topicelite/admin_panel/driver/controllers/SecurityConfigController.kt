package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.SecurityConfig
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.repositories.SecurityConfigRepository
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam

/** Sicherheits-Konfiguration (`/admin/config/security`): Prüfung des Discord-Kontoalters. CheaterStats: [CheaterStatsConfigController]. */
@Controller
class SecurityConfigController(
    private val securityConfigRepository: SecurityConfigRepository,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val moduleService: ModuleService,
) {

    @GetMapping("/admin/config/security")
    fun getSecurityConfig(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!SecurityConfigAccess.canView(webUser.permissions)) {
            return NO_PERMISSION
        }
        model.addAttribute("user", webUser)

        val config = securityConfigRepository.findFirst() ?: SecurityConfig()
        model.addAttribute("config", config)
        model.addAttribute("canEdit", webUser.permissions.canEditSecurityConfig)
        model.addAttribute("cheaterStatsEnabled", moduleService.isEnabled("cheaterstats"))

        return "admin/security-config"
    }

    @PostMapping("/admin/config/security")
    fun postSecurityConfig(
        @RequestParam minAccountAgeDays: Int,
        @RequestParam(required = false) accountAgeCheckEnabled: Boolean?,
        @RequestParam(required = false) accountAgeAutoBan: Boolean?,
        @RequestParam(required = false) accountAgeDiscordBan: Boolean?,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }

        val config = securityConfigRepository.findFirst() ?: SecurityConfig()
        config.minAccountAgeDays = minAccountAgeDays
        config.accountAgeCheckEnabled = accountAgeCheckEnabled ?: false
        config.accountAgeAutoBan = accountAgeAutoBan ?: false
        config.accountAgeDiscordBan = accountAgeDiscordBan ?: false

        securityConfigRepository.save(config)

        return "redirect:/admin/config/security?saved"
    }
}

/**
 * Who may open the security configuration pages: [WebUserPermissions.canViewSecurityConfig] reads,
 * [WebUserPermissions.canEditSecurityConfig] reads and saves (every POST checks only the latter).
 */
object SecurityConfigAccess {
    fun canView(p: WebUserPermissions): Boolean =
        p.canViewSecurityConfig || p.canEditSecurityConfig
}
