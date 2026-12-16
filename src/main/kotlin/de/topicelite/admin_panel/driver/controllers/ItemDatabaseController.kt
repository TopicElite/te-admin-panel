package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.BridgeItemStore
import de.topicelite.admin_panel.inventory.ItemDbResult
import de.topicelite.admin_panel.inventory.ItemPublicationService
import de.topicelite.admin_panel.inventory.ItemRouteKind
import de.topicelite.admin_panel.inventory.ItemRoutes
import de.topicelite.admin_panel.inventory.ItemServerStatus
import de.topicelite.admin_panel.inventory.ItemStatusService
import de.topicelite.admin_panel.services.deploy.DeployRights
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/**
 * `/fivem/items/database`: items over the database route per server (docs/items.md) — status per item, publish,
 * revisions with rollback, mailbox actions, the one-time import and the route of the server.
 *
 * Rights: `canManageItems` for everything; publishing and rollback additionally the transfer right of the
 * server's kind (`canTransferDeployRequestsTest`/`…Live`, like a deploy transfer); the route only admins.
 */
@Controller
class ItemDatabaseController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val servers: GameServerService,
    private val roles: GameServerRoles,
    private val routes: ItemRoutes,
    private val publications: ItemPublicationService,
    private val status: ItemStatusService,
    private val messages: PanelMessages,
) {
    @GetMapping(PATH)
    fun page(@RequestParam(required = false) server: String?, model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION
        val all = servers.all()
        val selected = servers.find(ServerKey.parse(server)) ?: roles.server(ServerRole.WORKSHOP) ?: all.firstOrNull()
        model.addAttribute("webUser", webUser)
        model.addAttribute("servers", all)
        model.addAttribute("selected", selected)
        model.addAttribute("routeKinds", ItemRouteKind.entries)
        model.addAttribute("statuses", ItemServerStatus.entries)
        model.addAttribute("isAdmin", webUser.administrator)
        if (selected != null) {
            model.addAttribute("route", routes.of(selected))
            model.addAttribute("view", status.view(selected))
            model.addAttribute("history", publications.history(selected))
            model.addAttribute("mayPublish", mayPublish(webUser, selected))
            model.addAttribute("isLive", selected.kind == GameServerKind.LIVE)
            model.addAttribute("sources", all.filter { it.kind == GameServerKind.TEST })
            model.addAttribute("defaultSource", roles.server(ServerRole.WORKSHOP))
        }
        return "inventory/items-database"
    }

    @PostMapping("$PATH/{key}/publish")
    fun publish(
        @PathVariable key: String,
        @RequestParam(required = false) comment: String?,
        @RequestParam(required = false) source: String?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = withServer(key, authentication, redirect, publishing = true) { webUser, server ->
        publications.publish(server, servers.find(ServerKey.parse(source)), comment, actor(webUser))
    }

    @PostMapping("$PATH/{key}/rollback")
    fun rollback(
        @PathVariable key: String,
        @RequestParam revision: Int,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = withServer(key, authentication, redirect, publishing = true) { webUser, server ->
        publications.rollback(server, revision, actor(webUser))
    }

    @PostMapping("$PATH/{key}/request")
    fun request(
        @PathVariable key: String,
        @RequestParam action: String,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = withServer(key, authentication, redirect, publishing = false) { webUser, server ->
        if (action != BridgeItemStore.ACTION_RELOAD && action != BridgeItemStore.ACTION_REPORT) ItemDbResult(false, UiMessage("inventory.db.error.unknown-action"))
        else publications.request(server, action, actor(webUser))
    }

    @PostMapping("$PATH/{key}/import")
    fun import(
        @PathVariable key: String,
        @RequestParam(required = false) names: List<String>?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = withServer(key, authentication, redirect, publishing = false) { webUser, server ->
        if (names.isNullOrEmpty()) ItemDbResult(false, UiMessage("inventory.db.error.none-selected"))
        else status.import(server, names, webUser, webUser.permissions.canEditItemRawLua || webUser.administrator)
    }

    @PostMapping("$PATH/{key}/route")
    fun route(
        @PathVariable key: String,
        @RequestParam route: ItemRouteKind,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return notFound(redirect)
        routes.set(server, route, actor(webUser))
        redirect.addFlashAttribute("success", messages.get("inventory.db.msg.route", server.name, UiMessage(route.labelKey)))
        return back(server)
    }

    private fun withServer(
        key: String,
        authentication: Authentication,
        redirect: RedirectAttributes,
        publishing: Boolean,
        block: (WebUser, GameServer) -> ItemDbResult,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return notFound(redirect)
        if (publishing && !mayPublish(webUser, server)) {
            redirect.addFlashAttribute("error", messages.get("inventory.db.error.no-right", server.name))
            return back(server)
        }
        val result = block(webUser, server)
        redirect.addFlashAttribute(if (result.ok) "success" else "error", messages.get(result.message))
        return back(server)
    }

    private fun mayPublish(webUser: WebUser, server: GameServer): Boolean =
        webUser.administrator || DeployRights.mayTransfer(webUser.permissions, server.kind)

    private fun notFound(redirect: RedirectAttributes): String {
        redirect.addFlashAttribute("error", messages.get("inventory.db.error.no-server"))
        return "redirect:$PATH"
    }

    private fun back(server: GameServer) = "redirect:$PATH?server=${server.key}"

    private fun actor(webUser: WebUser) = AuditActor.of(webUser)

    companion object {
        const val PATH = "/fivem/items/database"
    }
}
