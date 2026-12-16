package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.inventory.InventoryFile
import de.topicelite.admin_panel.inventory.ItemFilePaths
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.devserver.DevRestartTarget
import de.topicelite.admin_panel.services.devserver.DevServerService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.txadmin.TxAdminClient
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Restarting the workshop server or one of its resources from the inventory pages (`fragments/devserver.html`),
 * right `canRestartTestServer`.
 */
@Controller
class DevServerController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val devServerService: DevServerService,
    moduleRestartTargets: ObjectProvider<DevRestartTarget>,
    private val itemFilePaths: ItemFilePaths,
    messages: PanelMessages,
    private val roles: GameServerRoles,
) : InventoryControllerBase(messages, roles, moduleRestartTargets) {

    /**
     * Only these resources may be restarted. The parameter comes from the form, so it never goes to txAdmin
     * unchecked, otherwise this would remote-control any resource of the dev server. Buyback shops and crafting
     * restart the resource their file lies in on the workshop server ([ItemFilePaths], no path = not restartable);
     * script modules add their pages through [DevRestartTarget] beans.
     */
    private val restartableResources: Map<String, String>
        get() {
            val workshop = roles.server(ServerRole.WORKSHOP)
            val own = listOf("sellshops" to InventoryFile.SELLSHOPS, "crafting" to InventoryFile.CRAFTING)
                .mapNotNull { (target, file) -> ItemFilePaths.resourceOf(itemFilePaths.path(workshop, file))?.let { target to it } }
            return own.toMap() + moduleTargets().associate { it.target to it.resource }
        }

    /** In the language of the request; txAdmin's own reply comes set apart as "txAdmin replied: …". */
    private fun failureText(result: TxAdminClient.ActionResult): String = result.ui?.let { messages.get(it) } ?: result.message

    private fun mayRestart(webUser: WebUser) = webUser.administrator || webUser.permissions.canRestartTestServer

    /** Players on the dev server, the basis of the confirmation dialog. */
    @GetMapping("/fivem/devserver/players")
    @ResponseBody
    fun devServerPlayers(authentication: Authentication): TxAdminService.PlayerList {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayRestart(webUser)) {
            return TxAdminService.PlayerList(emptyList(), 0, namesHidden = false, source = "none")
        }
        return devServerService.onlinePlayers()
    }

    @PostMapping("/fivem/devserver/restart")
    fun restartDevServer(
        @RequestParam(defaultValue = "/fivem/items") origin: String,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayRestart(webUser)) return NO_PERMISSION

        val result = devServerService.restartServer(webUser.user)
        ra.addFlashAttribute(
            if (result.success) "success" else "error",
            if (result.success) messages.get("inventory.restart.msg.server", workshopName()) else failureText(result),
        )
        return "redirect:${safeOrigin(origin)}"
    }

    @PostMapping("/fivem/devserver/restart-resource")
    fun restartDevResource(
        @RequestParam target: String,
        @RequestParam(defaultValue = "/fivem/crafting") origin: String,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayRestart(webUser)) return NO_PERMISSION

        val back = "redirect:${safeOrigin(origin)}"
        val resource = restartableResources[target] ?: run {
            ra.addFlashAttribute("error", messages.get("inventory.restart.error.unknown-target"))
            return back
        }

        val result = devServerService.restartResource(resource, webUser.user)
        ra.addFlashAttribute(
            if (result.success) "success" else "error",
            if (result.success) messages.get("inventory.restart.msg.resource", resource, workshopName()) else failureText(result),
        )
        return back
    }
}
