package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.onboarding.SetupGuide
import de.topicelite.admin_panel.services.fivem.BridgeRefusal
import de.topicelite.admin_panel.services.fivem.BridgeRefusals
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.QuickLinkService
import de.topicelite.admin_panel.services.update.PanelInstallation
import de.topicelite.admin_panel.services.update.PanelSelfUpdateService
import de.topicelite.admin_panel.services.update.ResourceUpdateNotices
import de.topicelite.admin_panel.services.update.UpdateCheckService
import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import java.util.Locale

@Controller
class DashboardController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val quickLinkService: QuickLinkService,
    private val setupGuide: SetupGuide,
    private val updateCheck: UpdateCheckService,
    private val resourceUpdates: ResourceUpdateNotices,
    private val bridgeRefusals: BridgeRefusals,
    private val servers: GameServerService,
    private val modules: ModuleService,
    private val installation: PanelInstallation,
    private val selfUpdate: PanelSelfUpdateService,
) {
    /** A refused bridge request for the dashboard card; [serverKey]/[serverName] `null` = key of no server. */
    data class BridgeRefusalCard(val serverKey: String?, val serverName: String?, val refusal: BridgeRefusal)

    @GetMapping("/dashboard")
    fun dashboard(authentication: Authentication, model: Model, request: HttpServletRequest, locale: Locale): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        model.addAttribute("webUser", webUser)
        model.addAttribute("noPermission", isNoPermissionRedirect(request.parameterMap.keys))
        model.addAttribute("quickLinks", quickLinkService.getVisibleFor(webUser))
        model.addAttribute("setupGuide", setupGuide.dashboardCard(webUser))
        val notice = updateCheck.notice(webUser, locale)
        model.addAttribute("updateNotice", notice)
        model.addAttribute("dockerUpdate", notice?.let { installation.dockerCommands(it.latest) })
        model.addAttribute("panelUpdate", if (webUser.administrator) selfUpdate.state(webUser) else null)
        model.addAttribute("resourceUpdates", resourceUpdates.card(webUser))
        model.addAttribute("bridgeRefusals", if (webUser.administrator) bridgeRefusalCards() else emptyList())
        // The immigration cards only make sense with the module on (off by default)
        model.addAttribute("immigrationActive", modules.isEnabled(PanelModules.IMMIGRATION))
        // Counts load via AJAX for a faster page build
        return "dashboard/view"
    }

    companion object {
        /**
         * Pages without the right send the user here with a marker such as `?NoPermission` or
         * `?noPermissionUserSanctionsActivity`; whatever its spelling, the dashboard says why the page did not open.
         */
        fun isNoPermissionRedirect(parameters: Collection<String>): Boolean =
            parameters.any { it.startsWith("nopermission", ignoreCase = true) }
    }

    /** Open refusals of bridge requests (`BridgeRefusals.open`), for owners and administrators, who can fix them on the server page. */
    private fun bridgeRefusalCards(): List<BridgeRefusalCard> {
        val open = bridgeRefusals.open()
        if (open.isEmpty()) return emptyList()
        val names = servers.all().associate { it.key to it.name }
        return open.map { BridgeRefusalCard(it.serverKey, it.serverKey?.let(names::get), it.refusal) }
    }

    @GetMapping("/dashboard/multipleids")
    fun dashboardMultipleIds(authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        // Same right as its data (`/api/dashboard/multipleids`): without it the page would open empty.
        if (!webUser.permissions.canViewUser) return NO_PERMISSION
        model.addAttribute("webUser", webUser)
        return "dashboard/multiple_ids"
    }

    @GetMapping("/dashboard/sharedids")
    fun dashboardSharedIds(authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) return NO_PERMISSION
        model.addAttribute("webUser", webUser)
        return "dashboard/shared_ids"
    }
}
