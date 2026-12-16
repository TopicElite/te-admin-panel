package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordOption
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.ToolPermissionGroupService
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService.ConfigException
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService.NotVisibleException
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Bereich „Configs" der txAdmin-Seite: `.cfg` im Datenordner der Server.
 * Die Liste lädt der Reiter auf `/fivem/txadmin` nach (Fragment `fivem/txadmin-configs :: list`),
 * bearbeitet wird auf einer eigenen Seite (`fivem/txadmin-config.html`).
 *
 * **Alle Rechte prüft `TxAdminConfigService`** (übergeordnet `canManageTxAdminConfigs<Test|Live>`, sonst je
 * Datei Tool-Gruppe oder Discord-Rolle). Eine Datei, die der Nutzer nicht sehen darf, ist eine 404.
 * Details: `docs/handbook/txadmin.md#configs`.
 */
@Controller
@RequestMapping("/fivem/txadmin/configs")
class TxAdminConfigController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val configService: TxAdminConfigService,
    private val groupService: ToolPermissionGroupService,
    private val servers: GameServerService,
    private val discordGateway: DiscordGateway,
    private val messages: PanelMessages,
) {
    private val logger = LoggerFactory.getLogger(TxAdminConfigController::class.java)

    /** Nicht vorhanden oder nicht freigegeben — für den Nutzer dasselbe, also 404 statt 403. */
    @ExceptionHandler(NotVisibleException::class)
    fun notVisible(response: HttpServletResponse) {
        response.sendError(HttpStatus.NOT_FOUND.value())
    }

    private fun server(key: String?): GameServer = servers.find(ServerKey.parse(key)) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

    private fun user(authentication: Authentication): WebUser = discordOAuth2Service.getWebUser(authentication)

    /** Liste für den Reiter „Configs" (HTML-Fragment, per JS nachgeladen). */
    @GetMapping("/list")
    fun list(authentication: Authentication, @RequestParam server: String, model: Model): String {
        val webUser = user(authentication)
        val srv = server(server)
        if (!configService.hasAnyAccess(webUser, srv)) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val result = configService.list(webUser, srv)
        model.addAttribute("server", srv)
        model.addAttribute("rows", result.rows)
        model.addAttribute("listError", result.error?.let { messages.get(it) })
        model.addAttribute("canManage", configService.canManage(webUser, srv))
        return "fivem/txadmin-configs :: list"
    }

    @PostMapping("/create")
    fun create(
        authentication: Authentication,
        @RequestParam server: String,
        @RequestParam name: String,
        @RequestParam(defaultValue = "") description: String,
        @RequestParam(defaultValue = "") comment: String,
        ra: RedirectAttributes,
    ): String {
        val webUser = user(authentication)
        val srv = server(server)
        return try {
            val file = configService.create(webUser, srv, name, description, comment)
            ra.addFlashAttribute("success", messages.get("txadmin.config.created", file.path))
            "redirect:/fivem/txadmin/configs/${file.id}?server=${srv.key}"
        } catch (e: ConfigException) {
            ra.addFlashAttribute("error", messages.get(e.ui))
            "redirect:/fivem/txadmin?server=${srv.key}&tab=configs"
        } catch (e: TxAdminConfigFileStore.StoreException) {
            ra.addFlashAttribute("error", messages.get(e.ui))
            "redirect:/fivem/txadmin?server=${srv.key}&tab=configs"
        }
    }

    @GetMapping("/{id}")
    fun editor(authentication: Authentication, @PathVariable id: Long, @RequestParam server: String, model: Model): String {
        val webUser = user(authentication)
        val srv = server(server)
        val editor = try {
            configService.editor(webUser, srv, id)
        } catch (e: TxAdminConfigFileStore.StoreException) {
            model.addAttribute("loadError", messages.get(e.ui))
            null
        }
        val file = editor?.file ?: configService.requireFile(webUser, srv, id)
        val canManage = configService.canManage(webUser, srv)
        model.addAttribute("webUser", webUser)
        model.addAttribute("server", srv)
        model.addAttribute("otherServers", servers.all().filter { it != srv })
        model.addAttribute("file", file)
        model.addAttribute("editor", editor)
        model.addAttribute("canManage", canManage)
        // Entwurf nach einem abgelehnten Speichern (Flash) statt des Plattenstands — sonst wäre die Arbeit weg.
        val draft = model.getAttribute("draft") as? String
        model.addAttribute("editorText", draft ?: editor?.text ?: "")
        model.addAttribute("groupIds", file.groups.mapNotNull { it.id }.toSet())
        if (canManage) {
            model.addAttribute("allGroups", groupService.getAll())
            model.addAttribute(
                "discordRoles",
                discordGateway.guild()?.roles.orEmpty().filter { !it.isPublicRole }.sortedByDescending { it.position }
                    .map { DiscordOption(it.idLong, it.name) },
            )
        }
        return "fivem/txadmin-config"
    }

    @PostMapping("/{id}/save")
    fun save(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam server: String,
        @RequestParam content: String,
        @RequestParam baseSha: String,
        @RequestParam(defaultValue = "") comment: String,
        ra: RedirectAttributes,
    ): String {
        val srv = server(server)
        return write(ra, srv, id, draft = content) { configService.save(user(authentication), srv, id, content, baseSha, comment) }
    }

    @PostMapping("/{id}/rollback")
    fun rollback(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam server: String,
        @RequestParam revisionId: Long,
        @RequestParam baseSha: String,
        @RequestParam(defaultValue = "") comment: String,
        ra: RedirectAttributes,
    ): String {
        val srv = server(server)
        return write(ra, srv, id, draft = null) { configService.rollback(user(authentication), srv, id, revisionId, baseSha, comment) }
    }

    @PostMapping("/{id}/copy")
    fun copy(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam server: String,
        @RequestParam other: String,
        @RequestParam baseSha: String,
        @RequestParam(defaultValue = "") comment: String,
        ra: RedirectAttributes,
    ): String {
        val srv = server(server)
        return write(ra, srv, id, draft = null) { configService.copyFromOther(user(authentication), srv, id, server(other), baseSha, comment) }
    }

    @PostMapping("/{id}/access")
    fun access(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam server: String,
        @RequestParam(required = false) groupIds: List<Long>?,
        @RequestParam(required = false) roleIds: List<Long>?,
        @RequestParam(defaultValue = "") description: String,
        ra: RedirectAttributes,
    ): String {
        val srv = server(server)
        configService.setAccess(user(authentication), srv, id, groupIds ?: emptyList(), roleIds ?: emptyList(), description)
        ra.addFlashAttribute("success", messages.get("txadmin.config.access-saved"))
        return "redirect:/fivem/txadmin/configs/$id?server=${srv.key}"
    }

    @GetMapping("/{id}/revision/{revisionId}")
    @ResponseBody
    fun revision(authentication: Authentication, @PathVariable id: Long, @PathVariable revisionId: Long, @RequestParam server: String): TxAdminConfigService.RevisionView {
        val view = configService.revision(user(authentication), server(server), id, revisionId, messages.get("format.date-time-seconds"))
        return view.copy(action = messages.get(UiMessage(view.action)), comment = messages.stored(view.comment).orEmpty())
    }

    @GetMapping("/{id}/compare")
    @ResponseBody
    fun compare(authentication: Authentication, @PathVariable id: Long, @RequestParam server: String, @RequestParam other: String): TxAdminConfigService.CompareView {
        val view = try {
            configService.compare(user(authentication), server(server), id, server(other))
        } catch (e: ConfigException) {
            TxAdminConfigService.CompareView(false, false, false, "", e.ui)
        } catch (e: TxAdminConfigFileStore.StoreException) {
            TxAdminConfigService.CompareView(false, false, false, "", e.ui)
        }
        return view.copy(message = view.ui?.let { messages.get(it) })
    }

    private fun write(ra: RedirectAttributes, srv: GameServer, id: Long, draft: String?, action: () -> TxAdminConfigService.SaveResult): String {
        try {
            val result = action()
            ra.addFlashAttribute("success", messages.get(result.message))
            if (result.warnings.isNotEmpty()) ra.addFlashAttribute("warnings", result.warnings.map { messages.get(it) })
        } catch (e: ConfigException) {
            ra.addFlashAttribute("error", messages.get(e.ui))
            if (draft != null) ra.addFlashAttribute("draft", draft)
        } catch (e: TxAdminConfigFileStore.StoreException) {
            ra.addFlashAttribute("error", messages.get(e.ui))
            if (draft != null) ra.addFlashAttribute("draft", draft)
        } catch (e: NotVisibleException) {
            throw e
        } catch (e: Exception) {
            logger.error("Config {} not written on {}", id, srv, e)
            ra.addFlashAttribute("error", messages.get("txadmin.config.unexpected", e.message ?: ""))
            if (draft != null) ra.addFlashAttribute("draft", draft)
        }
        return "redirect:/fivem/txadmin/configs/$id?server=${srv.key}"
    }
}
