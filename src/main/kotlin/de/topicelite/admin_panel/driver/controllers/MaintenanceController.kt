package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.MaintenanceService
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.i18n.PanelMessages
import net.dv8tion.jda.api.entities.Guild
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Schreib-Routen des Wartungsmodus. Die Ansicht ist ein Reiter der txAdmin-Seite
 * (`/fivem/txadmin?tab=maintenance`, `TxAdminController`); `/admin/maintenance` leitet dorthin weiter.
 */
@Controller
class MaintenanceController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val maintenanceService: MaintenanceService,
    private val discordGateway: DiscordGateway,
    private val servers: GameServerService,
    private val messages: PanelMessages,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    @GetMapping("/admin/maintenance")
    fun view(authentication: Authentication): String = managed(authentication) {}

    @PostMapping("/admin/maintenance/toggle")
    fun toggle(
        @RequestParam active: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = managed(authentication) { webUser ->
        maintenanceService.setActive(active, webUser)
        redirectAttributes.addFlashAttribute(
            "success",
            messages.get(if (active) "txadmin.maintenance.activated" else "txadmin.maintenance.deactivated"),
        )
    }

    @PostMapping("/admin/maintenance/texts")
    fun saveTexts(
        @RequestParam title: String,
        @RequestParam message: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = managed(authentication) {
        maintenanceService.saveTexts(title, message)
        redirectAttributes.addFlashAttribute("success", messages.get("txadmin.maintenance.texts-saved"))
    }

    @PostMapping("/admin/maintenance/kick-others")
    fun kickOthers(authentication: Authentication, redirectAttributes: RedirectAttributes): String = managed(authentication) {
        if (maintenanceService.kickNonBypassedPlayers()) {
            redirectAttributes.addFlashAttribute("success", messages.get("txadmin.maintenance.kick-started"))
        } else {
            redirectAttributes.addFlashAttribute("error", messages.get("txadmin.maintenance.kick-failed"))
        }
    }

    @PostMapping("/admin/maintenance/roles")
    fun addRole(
        @RequestParam discordRoleId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = managed(authentication) {
        val label = guild.getRoleById(discordRoleId)?.name ?: discordRoleId.toString()
        if (maintenanceService.addBypassRole(discordRoleId, label)) {
            redirectAttributes.addFlashAttribute("success", messages.get("txadmin.maintenance.role-added", label))
        } else {
            redirectAttributes.addFlashAttribute("error", messages.get("txadmin.maintenance.role-exists", label))
        }
    }

    @PostMapping("/admin/maintenance/roles/{id}/delete")
    fun removeRole(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = managed(authentication) {
        maintenanceService.removeBypassRole(id)
        redirectAttributes.addFlashAttribute("success", messages.get("txadmin.maintenance.role-removed"))
    }

    @PostMapping("/admin/maintenance/users")
    fun addUser(
        @RequestParam userId: Long,
        @RequestParam(defaultValue = "") note: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = managed(authentication) {
        if (maintenanceService.addBypassUser(userId, note)) {
            redirectAttributes.addFlashAttribute("success", messages.get("txadmin.maintenance.user-added"))
        } else {
            redirectAttributes.addFlashAttribute("error", messages.get("txadmin.maintenance.user-exists"))
        }
    }

    @PostMapping("/admin/maintenance/users/{id}/delete")
    fun removeUser(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = managed(authentication) {
        maintenanceService.removeBypassUser(id)
        redirectAttributes.addFlashAttribute("success", messages.get("txadmin.maintenance.user-removed"))
    }

    /** Typeahead für den Benutzer-Picker. */
    @GetMapping("/admin/maintenance/api/users")
    @ResponseBody
    fun searchUsers(@RequestParam(defaultValue = "") q: String, authentication: Authentication): List<UserOption> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return emptyList()

        return maintenanceService.searchUsers(q).mapNotNull { user ->
            user.id?.let {
                UserOption(
                    id = it,
                    label = if (user.discordTag.isNotBlank() && user.discordTag != user.username)
                        "${user.username} (${user.discordTag})" else user.username,
                    discordId = user.discordIdLong.toString(),
                )
            }
        }
    }

    private fun canManage(webUser: WebUser) = webUser.administrator || webUser.permissions.canManageMaintenance

    /** Recht prüfen, [action] ausführen, zurück auf den Reiter; ohne Recht aufs Dashboard. */
    private inline fun managed(authentication: Authentication, action: (WebUser) -> Unit): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION
        action(webUser)
        return backToPage()
    }

    /** Der Wartungsmodus gilt für den Server dieses Panels — dessen Reiter auf der txAdmin-Seite. */
    private fun backToPage(): String =
        "redirect:/fivem/txadmin?server=${servers.primary()?.key.orEmpty()}&tab=maintenance"
}
