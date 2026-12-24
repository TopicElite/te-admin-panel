package de.topicelite.admin_panel.configchannel

import de.topicelite.admin_panel.driver.controllers.NO_PERMISSION
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.AuditActor
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import org.springframework.web.util.UriUtils

/**
 * `/fivem/config`: config blocks of the script modules per server — route, state reported by the resource, publish to
 * test, take over to live, emergency publication, history with rollback, back to the file.
 *
 * Visible for owners/admins and whoever has the subject right of a block; all checks of publishing are in
 * [ConfigPublicationService]. The route only admins, like the route of the items. Blocks of resources without a
 * module ([GenericConfigBlock]) come from the game database of the chosen server and are edited as JSON; every form
 * carries the revision it was loaded with (`base`), so a newer one written meanwhile is not overwritten.
 */
@Controller
class ConfigChannelController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val servers: GameServerService,
    private val roles: GameServerRoles,
    private val blocks: ConfigBlocks,
    private val generic: GenericConfigBlocks,
    private val routes: ConfigRoutes,
    private val service: ConfigPublicationService,
    private val messages: PanelMessages,
) {
    @GetMapping(PATH)
    fun page(
        @RequestParam(required = false) server: String?,
        @RequestParam(required = false) block: String?,
        model: Model,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val modules = blocks.visibleTo(webUser)
        if (modules.isEmpty() && !GenericConfigBlock.mayEditAny(webUser)) return NO_PERMISSION
        val all = servers.all()
        val named = servers.find(ServerKey.parse(server))
        val selected = named ?: roles.server(ServerRole.WORKSHOP) ?: all.firstOrNull()
        // An unknown server= would show the work server under a foreign address; say so and fix the address.
        if (named == null && !server.isNullOrBlank() && selected != null) {
            redirect.addFlashAttribute("error", messages.get("config.error.server-not-found", server.trim().take(64), selected.name))
            val query = block?.takeIf { it.isNotBlank() }?.let { "&block=" + UriUtils.encodeQueryParam(it, Charsets.UTF_8) }.orEmpty()
            return "redirect:$PATH?server=${selected.key}$query"
        }
        val scan = generic.visibleTo(webUser, selected)
        val visible: List<ConfigBlock> = modules + scan.blocks
        val selectedBlock = visible.firstOrNull { it.key == block } ?: visible.firstOrNull()
        model.addAttribute("webUser", webUser)
        model.addAttribute("servers", all)
        model.addAttribute("selected", selected)
        model.addAttribute("blocks", visible)
        model.addAttribute("selectedBlock", selectedBlock)
        model.addAttribute("routeKinds", ConfigRouteKind.entries)
        model.addAttribute("isAdmin", webUser.administrator)
        model.addAttribute("channelMissing", scan.missingTables)
        model.addAttribute("channelUnreachable", scan.unreachable)
        if (selected != null && selectedBlock != null) {
            model.addAttribute("view", service.view(selected, selectedBlock))
            model.addAttribute("mayPublish", service.mayPublish(webUser, selectedBlock, selected))
            model.addAttribute("mayEmergency", service.mayUseEmergency(webUser) && selected.kind == GameServerKind.LIVE)
            model.addAttribute("isLive", selected.kind == GameServerKind.LIVE)
            model.addAttribute("sources", all.filter { it.kind == GameServerKind.TEST })
            model.addAttribute("defaultSource", roles.server(ServerRole.WORKSHOP))
            model.addAttribute("serverNames", all.associate { it.id to it.name })
        }
        return "fivem/config"
    }

    @PostMapping("$PATH/{key}/publish")
    fun publish(
        @PathVariable key: String,
        @RequestParam block: String,
        @RequestParam(required = false) comment: String?,
        @RequestParam(required = false) source: String?,
        @RequestParam(required = false) data: String?,
        @RequestParam(required = false) base: Int?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String {
        val from = servers.find(ServerKey.parse(source))
        return act(key, block, data, authentication, redirect, from ?: roles.server(ServerRole.WORKSHOP)) { user, server, b ->
            service.publish(server, b, from, comment, user, base)
        }
    }

    @PostMapping("$PATH/{key}/emergency")
    fun emergency(
        @PathVariable key: String,
        @RequestParam block: String,
        @RequestParam(required = false) comment: String?,
        @RequestParam(required = false) data: String?,
        @RequestParam(required = false) base: Int?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = act(key, block, data, authentication, redirect) { user, server, b -> service.emergency(server, b, comment, user, base) }

    @PostMapping("$PATH/{key}/rollback")
    fun rollback(
        @PathVariable key: String,
        @RequestParam block: String,
        @RequestParam revision: Int,
        @RequestParam(required = false) base: Int?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = act(key, block, null, authentication, redirect) { user, server, b -> service.rollback(server, b, revision, user, base) }

    @PostMapping("$PATH/{key}/file")
    fun useFile(
        @PathVariable key: String,
        @RequestParam block: String,
        @RequestParam(required = false) base: Int?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = act(key, block, null, authentication, redirect) { user, server, b -> service.useFile(server, b, user, expectedRevision = base) }

    @PostMapping("$PATH/{key}/route")
    fun route(
        @PathVariable key: String,
        @RequestParam block: String,
        @RequestParam route: ConfigRouteKind,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return notFound(redirect)
        val b = blocks.find(block) ?: return notFound(redirect)
        if (routes.set(server, b, route, AuditActor.of(webUser))) {
            redirect.addFlashAttribute("success", messages.get("config.msg.route", server.name, UiMessage(route.labelKey)))
        } else {
            redirect.addFlashAttribute("error", messages.get("config.error.no-file-route"))
        }
        return back(server, b)
    }

    /**
     * [data] = JSON of the editor, only for a generic block. A generic block must exist on the target or on [source]
     * (a live server that never had it takes it from the test server).
     */
    private fun act(
        key: String,
        block: String,
        data: String?,
        authentication: Authentication,
        redirect: RedirectAttributes,
        source: GameServer? = null,
        action: (WebUser, GameServer, ConfigBlock) -> ConfigResult,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val server = servers.find(ServerKey.parse(key)) ?: return notFound(redirect)
        val b = blocks.visibleTo(webUser).firstOrNull { it.key == block }
            ?: generic.find(webUser, block, server, source)?.withDraft(data)
            ?: return NO_PERMISSION
        val result = action(webUser, server, b)
        redirect.addFlashAttribute(if (result.ok) "success" else "error", messages.get(result.message))
        return back(server, b)
    }

    private fun notFound(redirect: RedirectAttributes): String {
        redirect.addFlashAttribute("error", messages.get("config.error.no-server"))
        return "redirect:$PATH"
    }

    private fun back(server: GameServer, block: ConfigBlock) =
        "redirect:$PATH?server=${server.key}&block=${UriUtils.encodeQueryParam(block.key, Charsets.UTF_8)}"

    companion object {
        const val PATH = "/fivem/config"
    }
}
