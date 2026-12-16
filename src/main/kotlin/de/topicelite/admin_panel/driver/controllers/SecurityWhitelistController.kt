package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.repositories.CheaterStatsEntryRepository
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam

/** Security-Whitelist (`/admin/security/whitelist`) und CheaterStats-Übersicht (`/activity/cheaterstats`). */
@Controller
class SecurityWhitelistController(
    private val securityWhitelistRepository: SecurityWhitelistRepository,
    private val cheaterStatsEntryRepository: CheaterStatsEntryRepository,
    private val userService: UserService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMApiService: FiveMApiService
) {
    private val entries = SecurityWhitelistEntries(securityWhitelistRepository, fiveMApiService)

    @GetMapping("/admin/security/whitelist")
    fun getSecurityWhitelist(
        @RequestParam(defaultValue = "0") page: Int,
        model: Model,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewSecurityWhitelist) {
            return NO_PERMISSION
        }
        model.addAttribute("user", webUser)

        val pageable = PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "whitelistedAt"))
        val whitelistPage = securityWhitelistRepository.findAllPaged(pageable)

        model.addAttribute("whitelistEntries", whitelistPage.content)
        model.addAttribute("currentPage", page)
        model.addAttribute("totalPages", whitelistPage.totalPages)
        model.addAttribute("canEdit", webUser.permissions.canEditSecurityWhitelist)

        return "admin/security-whitelist"
    }

    @PostMapping("/admin/security/whitelist/add")
    fun addToSecurityWhitelist(
        @RequestParam discordId: Long,
        @RequestParam reason: String,
        @RequestParam(required = false) bypassAccountAge: Boolean?,
        @RequestParam(required = false) bypassCheaterStats: Boolean?,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityWhitelist) {
            return NO_PERMISSION
        }

        val user = DiscordId.orNull(discordId)?.let { userService.checkUserAndCreateByDiscordIdLong(it) }
            ?: return "redirect:/admin/security/whitelist?error=userNotFound"
        if (!entries.add(user, webUser, reason, bypassAccountAge ?: false, bypassCheaterStats ?: false)) {
            return "redirect:/admin/security/whitelist?error=alreadyWhitelisted"
        }
        return "redirect:/admin/security/whitelist?added"
    }

    @PostMapping("/admin/security/whitelist/{id}/edit")
    fun editSecurityWhitelist(
        @PathVariable id: Long,
        @RequestParam reason: String,
        @RequestParam(required = false) bypassAccountAge: Boolean?,
        @RequestParam(required = false) bypassCheaterStats: Boolean?,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityWhitelist) {
            return NO_PERMISSION
        }

        val whitelist = securityWhitelistRepository.findById(id).orElse(null)
            ?: return "redirect:/admin/security/whitelist?error=notFound"

        whitelist.reason = reason
        whitelist.bypassAccountAge = bypassAccountAge ?: false
        whitelist.bypassCheaterStats = bypassCheaterStats ?: false

        securityWhitelistRepository.save(whitelist)

        return "redirect:/admin/security/whitelist?updated"
    }

    @PostMapping("/admin/security/whitelist/{id}/delete")
    fun deleteSecurityWhitelist(
        @PathVariable id: Long,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityWhitelist) {
            return NO_PERMISSION
        }

        val whitelist = securityWhitelistRepository.findById(id).orElse(null)
        val discordId = DiscordId.orNull(whitelist?.user?.discordIdLong)

        securityWhitelistRepository.deleteById(id)

        if (discordId != null) {
            fiveMApiService.updateWhitelist(discordId, false, webUser.user.username)
        }

        return "redirect:/admin/security/whitelist?deleted"
    }

    @GetMapping("/activity/cheaterstats")
    fun getCheaterStatsOverview(
        @RequestParam(defaultValue = "0") page: Int,
        model: Model,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewSecurityWhitelist) {
            return NO_PERMISSION
        }
        model.addAttribute("user", webUser)

        val pageable = PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "detectedAt"))
        val entriesPage = cheaterStatsEntryRepository.findAllPaged(pageable)

        model.addAttribute("entries", entriesPage.content)
        model.addAttribute("currentPage", page)
        model.addAttribute("totalPages", entriesPage.totalPages)
        model.addAttribute("canEdit", webUser.permissions.canEditSecurityWhitelist)

        return "admin/cheaterstats-overview"
    }

    @PostMapping("/activity/cheaterstats/{userId}/whitelist")
    fun whitelistFromCheaterStats(
        @PathVariable userId: Long,
        @RequestParam reason: String,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityWhitelist) {
            return NO_PERMISSION
        }

        val user = userService.getById(userId)
        if (!entries.add(user, webUser, reason, bypassAccountAge = false, bypassCheaterStats = true)) {
            return "redirect:/activity/cheaterstats?error=alreadyWhitelisted"
        }
        return "redirect:/activity/cheaterstats?whitelisted"
    }
}
