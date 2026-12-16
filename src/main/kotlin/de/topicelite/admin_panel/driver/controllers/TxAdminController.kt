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
import de.topicelite.admin_panel.services.settings.MaintenanceService
import de.topicelite.admin_panel.services.txadmin.TxAdminClient.ActionResult
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService
import de.topicelite.admin_panel.services.txadmin.TxAdminException
import de.topicelite.admin_panel.services.txadmin.TxAdminRights
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import de.topicelite.admin_panel.utils.ConfirmName
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalTime
import java.time.format.DateTimeParseException

/**
 * txAdmin-Steuerung (`/fivem/txadmin`): Server, Restart-Plan, Resources, Live-Konsole und Logs für alle
 * eingerichteten Server (`/settings/servers`), umschaltbar über `?server=<key>`.
 *
 * Rechte je **Art** des Servers ([TxAdminRights]): ein Satz für Testserver (`…Test`), einer für Live-Server
 * (`…Live`). Resources steuern gibt es nur für Testserver.
 * Dazu der Reiter **Wartungsmodus** (`canManageMaintenance`) — nur beim Hauptserver; seine
 * Formulare posten weiter an `MaintenanceController` (`/admin/maintenance/…`).
 * Resources steuern geht auf Live-Servern nie — der Service lehnt es unabhängig von den Rechten ab.
 * Dazu der Reiter **Configs** (`.cfg` im Datenordner) — Rechte prüft `TxAdminConfigService`, die
 * Routen liegen in `TxAdminConfigController`; er braucht keinen txAdmin-Zugang.
 * Details: `docs/handbook/txadmin.md`.
 */
@Controller
@RequestMapping("/fivem/txadmin")
class TxAdminController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val txAdminService: TxAdminService,
    private val maintenanceService: MaintenanceService,
    private val discordGateway: DiscordGateway,
    private val txAdminConfigService: TxAdminConfigService,
    private val servers: GameServerService,
    private val messages: PanelMessages,
) {
    /** Was der Nutzer auf **diesem** Server darf. `null` = gar nichts. */
    data class Access(
        val server: GameServer,
        val control: Boolean,
        val schedule: Boolean,
        val viewResources: Boolean,
        val manageResources: Boolean,
        val viewConsole: Boolean,
        val useConsole: Boolean,
        val viewLogs: Boolean,
        /** Wartungsmodus — nur für den Server dieses Panels, Recht `canManageMaintenance`. */
        val maintenance: Boolean,
        /** Reiter „Configs": übergeordnetes Recht oder mindestens eine freigegebene Datei. */
        val configs: Boolean = false,
    ) {
        /** Irgendein txAdmin-Recht (ohne Wartungsmodus, der läuft nicht über txAdmin). */
        val txAdmin: Boolean
            get() = control || schedule || viewResources || viewConsole || viewLogs
    }

    private fun access(webUser: WebUser, server: GameServer): Access? {
        // `getWebUser()` liefert die effektiven Rechte — Admins haben dort ohnehin alles.
        val rights = TxAdminRights.of(webUser.permissions, server.kind)
        val access = Access(
            server = server,
            control = rights.control,
            schedule = rights.schedule,
            viewResources = rights.viewResources,
            manageResources = rights.manageResources,
            viewConsole = rights.viewConsole,
            useConsole = rights.useConsole,
            viewLogs = rights.viewLogs,
            maintenance = webUser.permissions.canManageMaintenance && server.primaryServer,
            configs = txAdminConfigService.hasAnyAccess(webUser, server),
        )
        return access.takeIf { it.txAdmin || it.maintenance || it.configs }
    }

    /** Für die txAdmin-Routen: Server muss konfiguriert sein und der Nutzer dort ein txAdmin-Recht haben. */
    private fun requireAccess(webUser: WebUser, key: String?): Access {
        val server = servers.find(ServerKey.parse(key)) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        if (!txAdminService.isConfigured(server)) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val acc = access(webUser, server)
        if (acc == null || !acc.txAdmin) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return acc
    }

    /** Server, die im Umschalter erscheinen: txAdmin eingerichtet + Recht, oder Wartungsmodus. */
    private fun visibleServers(webUser: WebUser): List<GameServer> = servers.all().filter { s ->
        val a = access(webUser, s) ?: return@filter false
        (a.txAdmin && txAdminService.isConfigured(s)) || a.maintenance || a.configs
    }

    private fun mayUseTxAdmin(webUser: WebUser): Boolean =
        webUser.permissions.canManageMaintenance || TxAdminRights.anyKind(webUser.permissions) || txAdminConfigService.navVisible(webUser)

    @GetMapping
    fun page(
        model: Model,
        authentication: Authentication,
        @RequestParam(required = false) server: String?,
        @RequestParam(defaultValue = "control") tab: String,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val allowed = visibleServers(webUser)
        if (allowed.isEmpty() && !mayUseTxAdmin(webUser)) return NO_PERMISSION

        model.addAttribute("webUser", webUser)
        model.addAttribute("servers", allowed)
        if (allowed.isEmpty()) {
            model.addAttribute("notConfigured", true)
            return "fivem/txadmin"
        }
        val selected = servers.find(ServerKey.parse(server))?.takeIf { it in allowed } ?: allowed.first()
        val acc = access(webUser, selected)!!
        // Live-Teil (Status, SSE) nur, wenn txAdmin für diesen Server eingerichtet ist und der Nutzer
        // dort ein txAdmin-Recht hat. Sonst bleibt allein der Wartungsmodus.
        val live = acc.txAdmin && txAdminService.isConfigured(selected)
        val tabs = buildList {
            if (live && (acc.control || acc.schedule)) add("control")
            if (acc.maintenance) add("maintenance")
            if (live && acc.viewResources) add("resources")
            if (live && acc.viewConsole) add("console")
            if (live && acc.viewLogs) add("logs")
            if (acc.configs) add("configs")
        }
        val selectedTab = tab.takeIf { it in tabs } ?: tabs.firstOrNull() ?: "control"

        model.addAttribute("server", selected)
        model.addAttribute("access", acc)
        model.addAttribute("live", live)
        model.addAttribute("tabs", tabs)
        model.addAttribute("tab", selectedTab)
        model.addAttribute("canManageConfigs", acc.configs && txAdminConfigService.canManage(webUser, selected))
        if (live && acc.viewLogs) model.addAttribute("actionLog", txAdminService.actionLog(selected))
        // false only when txAdmin says the panel's account lacks console.write: input locked with a hint
        model.addAttribute("consoleWritable",
            !(live && acc.useConsole && "console" in tabs) || txAdminService.consoleWritable(selected) != false)
        if (acc.maintenance) {
            model.addAttribute("config", maintenanceService.findOrCreate())
            model.addAttribute("bypassRoles", maintenanceService.getBypassRoles())
            model.addAttribute("bypassUsers", maintenanceService.getBypassUsers())
            model.addAttribute(
                "discordRoles",
                discordGateway.guild()?.roles.orEmpty().filter { !it.isPublicRole }.sortedByDescending { it.position }
                    .map { DiscordOption(it.idLong, it.name) },
            )
        }
        return "fivem/txadmin"
    }

    /** Live-Daten (Status, Konsole, Server-Log) per SSE — Inhalte je nach Recht. */
    @GetMapping("/live", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    @ResponseBody
    fun live(authentication: Authentication, @RequestParam server: String, response: HttpServletResponse): SseEmitter {
        val acc = requireAccess(discordOAuth2Service.getWebUser(authentication), server)
        response.disableProxyBuffering()
        return txAdminService.subscribe(acc.server, console = acc.viewConsole, serverLog = acc.viewLogs)
    }

    /** Spieler auf dem Server — für den Bestätigungs-Dialog vor Neustart/Stopp. */
    @GetMapping("/players")
    @ResponseBody
    fun players(authentication: Authentication, @RequestParam server: String): TxAdminService.PlayerList {
        val acc = requireAccess(discordOAuth2Service.getWebUser(authentication), server)
        if (!acc.control) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return txAdminService.onlinePlayers(acc.server)
    }

    /**
     * Spielerliste unter „Steuerung" — nur für den Server dieses Panels (für den anderen kennt das
     * Panel keine Spieler, `players.json` ist anonymisiert). Links nur mit den Rechten der Zielseiten.
     */
    @GetMapping("/online")
    @ResponseBody
    fun onlinePlayers(authentication: Authentication, @RequestParam server: String): Map<String, Any?> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val acc = requireAccess(webUser, server)
        if (!acc.control && !acc.schedule) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        if (!acc.server.primaryServer) {
            return mapOf("available" to false, "count" to txAdminService.onlinePlayers(acc.server).count)
        }
        return mapOf(
            "available" to true,
            "players" to txAdminService.onlinePlayerRows(),
            "canViewUser" to webUser.permissions.canViewUser,
            "canViewChar" to webUser.permissions.canViewFiveMCharacterDetails,
        )
    }

    @PostMapping("/server")
    fun serverControl(
        authentication: Authentication,
        @RequestParam server: String,
        @RequestParam action: String,
        @RequestParam(required = false) confirmName: String?,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val acc = requireAccess(webUser, server)
        if (!acc.control) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        val target = acc.server

        val result = when (action) {
            "start" -> txAdminService.startServer(target, webUser.user)
            // Stopp und Neustart werfen alle Spieler raus — Stufe 3, Servername muss getippt werden.
            "stop", "restart" -> {
                if (!ConfirmName.matches(confirmName, target.name)) {
                    flash(ra, failure(UiMessage("txadmin.confirm-mismatch", target.name)))
                    return redirect(target, "control")
                }
                if (action == "stop") txAdminService.stopServer(target, webUser.user)
                else txAdminService.restartServer(target, webUser.user)
            }
            else -> failure(UiMessage("txadmin.action.unknown"))
        }
        flash(ra, result, when (action) {
            "start" -> messages.get("txadmin.server.starting", target.name)
            "stop" -> messages.get("txadmin.server.stopped", target.name)
            else -> messages.get("txadmin.server.restarting", target.name)
        })
        return redirect(target, "control")
    }

    @PostMapping("/schedule")
    fun schedule(
        authentication: Authentication,
        @RequestParam server: String,
        @RequestParam action: String,
        @RequestParam(required = false) time: String?,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val acc = requireAccess(webUser, server)
        if (!acc.schedule) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        val target = acc.server

        when (action) {
            "skip" -> flash(ra, txAdminService.setNextSkip(target, true, webUser.user), messages.get("txadmin.schedule.skipped"))
            "unskip" -> flash(ra, txAdminService.setNextSkip(target, false, webUser.user), messages.get("txadmin.schedule.unskipped"))
            "once" -> {
                val parsed = try {
                    LocalTime.parse(time?.trim() ?: "")
                } catch (_: DateTimeParseException) {
                    null
                }
                if (parsed == null) {
                    flash(ra, failure(UiMessage("txadmin.schedule.time-invalid")))
                } else {
                    flash(ra, txAdminService.scheduleOnce(target, parsed, webUser.user),
                        messages.get("txadmin.schedule.once-set", "%02d:%02d".format(parsed.hour, parsed.minute)))
                }
            }
            else -> flash(ra, failure(UiMessage("txadmin.action.unknown")))
        }
        return redirect(target, "control")
    }

    @GetMapping("/resources")
    @ResponseBody
    fun resources(authentication: Authentication, @RequestParam server: String): Map<String, Any?> {
        val acc = requireAccess(discordOAuth2Service.getWebUser(authentication), server)
        if (!acc.viewResources) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return try {
            mapOf("resources" to txAdminService.resources(acc.server), "canManage" to acc.manageResources)
        } catch (e: Exception) {
            mapOf("error" to messages.get(TxAdminException.uiOf(e, "txadmin.resources.unavailable")))
        }
    }

    @PostMapping("/resources")
    @ResponseBody
    fun resourceCommand(
        authentication: Authentication,
        @RequestParam server: String,
        @RequestParam action: String,
        @RequestParam(required = false) resource: String?,
    ): ActionResult {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val acc = requireAccess(webUser, server)
        if (!acc.manageResources) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        val resAction = TxAdminService.ResourceAction.entries.firstOrNull { it.name.equals(action, ignoreCase = true) }
            ?: return forPage(failure(UiMessage("txadmin.action.unknown")))
        return forPage(txAdminService.resourceCommand(acc.server, resAction, resource, webUser.user))
    }

    @PostMapping("/console")
    @ResponseBody
    fun consoleCommand(
        authentication: Authentication,
        @RequestParam server: String,
        @RequestParam command: String,
    ): ActionResult {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val acc = requireAccess(webUser, server)
        if (!acc.useConsole) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        if (command.length > 2_000) return forPage(failure(UiMessage("txadmin.console.too-long")))
        return forPage(txAdminService.consoleCommand(acc.server, command, webUser.user))
    }

    @GetMapping("/logs/system")
    @ResponseBody
    fun systemLog(authentication: Authentication, @RequestParam server: String, @RequestParam scope: String): Map<String, String> {
        val acc = requireAccess(discordOAuth2Service.getWebUser(authentication), server)
        if (!acc.viewLogs) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return try {
            mapOf("data" to txAdminService.systemLog(acc.server, scope))
        } catch (e: Exception) {
            mapOf("error" to messages.get(TxAdminException.uiOf(e, "txadmin.log.unavailable")))
        }
    }

    @GetMapping("/logs/server-older")
    @ResponseBody
    fun serverLogOlder(authentication: Authentication, @RequestParam server: String, @RequestParam ref: Long): Any {
        val acc = requireAccess(discordOAuth2Service.getWebUser(authentication), server)
        if (!acc.viewLogs) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return try {
            txAdminService.serverLogOlder(acc.server, ref)
        } catch (e: Exception) {
            mapOf("error" to messages.get(TxAdminException.uiOf(e, "txadmin.log.unavailable")))
        }
    }

    /** A refusal of the controller itself; nothing reaches txAdmin or the protocol. */
    private fun failure(ui: UiMessage) = ActionResult(false, ui.key, ui)

    /** The result's text in the language of the request: own message, else txAdmin's own text. */
    private fun text(result: ActionResult): String = result.ui?.let { messages.get(it) } ?: result.message

    /** For the page scripts (JSON): the message already translated. */
    private fun forPage(result: ActionResult) = ActionResult(result.success, text(result))

    private fun flash(ra: RedirectAttributes, result: ActionResult, successText: String? = null) {
        if (result.success) {
            // txAdmin's own success text only repeats the panel's ("The server is now restarting.") in its language
            val detail = text(result).takeUnless { successText != null && result.isTxAdminReply }
            ra.addFlashAttribute("success", listOfNotNull(successText, detail).joinToString(" — "))
        } else {
            ra.addFlashAttribute("error", text(result))
        }
    }

    private fun redirect(server: GameServer, tab: String) = "redirect:/fivem/txadmin?server=${server.key}&tab=$tab"
}
