package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.services.txadmin.TxAdminRights
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenRateLimiter
import de.topicelite.admin_panel.services.txadmin.TxAdminClient.ActionResult
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import de.topicelite.admin_panel.utils.ConfirmName
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * txAdmin der **Testserver** per Token (`docs/api.md`). Ein Server der Art LIVE ist hier ein
 * `404 UNKNOWN_SERVER`, wie ein unbekannter. Jede Aktion prüft zusätzlich zum Scope genau das Browser-Recht
 * ([TxAdminRights]) und läuft über dieselben `TxAdminService`-Methoden, landet also auch im txAdmin-Protokoll
 * des Panels (unter dem Besitzer des Tokens).
 */
@RestController
@RequestMapping("/api/v1/txadmin")
class ApiV1TxAdminController(
    private val txAdminService: TxAdminService,
    private val servers: GameServerService,
    private val webUserRepository: WebUserRepository,
    private val rateLimiter: ApiTokenRateLimiter,
) {
    private val log = LoggerFactory.getLogger(ApiV1TxAdminController::class.java)

    /** Testserver, die dieses Panel kennt; `key` gehört in die Adressen der übrigen Routen. */
    @GetMapping("/servers")
    fun servers(authentication: Authentication, request: HttpServletRequest): Map<String, Any?> = ApiV1.logged(request) {
        ApiV1.principal(authentication)
        val list = servers.all().filterNot { it.isLive }
            .map { linkedMapOf("key" to it.key, "name" to it.name, "configured" to txAdminService.isConfigured(it)) }
        linkedMapOf("count" to list.size, "servers" to list)
    }

    @GetMapping("/{server}/status")
    fun status(authentication: Authentication, @PathVariable server: String, request: HttpServletRequest): Map<String, Any?> = ApiV1.logged(request) {
        ApiV1.principal(authentication)
        val target = configured(server)
        val st = txAdminService.status(target)
        linkedMapOf(
            "server" to target.key,
            "connected" to st.connected,
            "error" to st.error,
            "running" to st.running,
            "health" to st.health,
            "healthReason" to st.healthReason,
            "uptimeMs" to st.uptimeMs,
            "nextRestartAt" to st.nextRestartAt,
            "nextSkip" to st.nextSkip,
        )
    }

    @GetMapping("/{server}/resources")
    fun resources(authentication: Authentication, @PathVariable server: String, request: HttpServletRequest): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireRight(principal, "txAdmin Resources ansehen (Testserver)") { it.viewResources }
        val target = configured(server)
        val list = try {
            txAdminService.resources(target)
        } catch (e: Exception) {
            throw ApiRequestException(422, "TXADMIN_ERROR", e.message ?: "Resource-Liste nicht abrufbar.")
        }
        linkedMapOf("count" to list.size, "resources" to list)
    }

    /** Ende der Live-Konsole als Text (`chars`, Standard 20 000, höchstens 100 000). */
    @GetMapping("/{server}/console")
    fun console(
        authentication: Authentication,
        @PathVariable server: String,
        @RequestParam(defaultValue = "20000") chars: Int,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireRight(principal, "txAdmin Konsole ansehen (Testserver)") { it.viewConsole }
        val target = configured(server)
        linkedMapOf("text" to txAdminService.consoleTail(target, chars.coerceIn(100, MAX_CONSOLE_CHARS)))
    }

    /** System-Log (`scope=console`) oder Aktions-Log (`scope=action`) von txAdmin selbst. */
    @GetMapping("/{server}/logs/system")
    fun systemLog(
        authentication: Authentication,
        @PathVariable server: String,
        @RequestParam(defaultValue = "console") scope: String,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        requireLogs(ApiV1.principal(authentication))
        if (scope !in setOf("console", "action")) throw ApiRequestException(400, "INVALID_FIELD", "scope: console oder action.")
        val target = configured(server)
        val data = try {
            txAdminService.systemLog(target, scope)
        } catch (e: Exception) {
            throw ApiRequestException(422, "TXADMIN_ERROR", e.message ?: "Log nicht abrufbar.")
        }
        linkedMapOf("scope" to scope, "text" to data)
    }

    /** Letzte Einträge des Server-Logs (Joins, Chat, Tode …), `limit` Standard 200, höchstens 2000. */
    @GetMapping("/{server}/logs/server")
    fun serverLog(
        authentication: Authentication,
        @PathVariable server: String,
        @RequestParam(defaultValue = "200") limit: Int,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        requireLogs(ApiV1.principal(authentication))
        val target = configured(server)
        val entries = txAdminService.serverLogTail(target, limit.coerceIn(1, 2000))
        linkedMapOf("count" to entries.size, "entries" to entries)
    }

    /** `{action: start|stop|ensure|restart|refresh, resource}` — `refresh` ohne `resource`. */
    @PostMapping("/{server}/resources")
    fun resourceCommand(
        authentication: Authentication,
        @PathVariable server: String,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireRight(principal, "txAdmin Resources steuern (Testserver)") { it.manageResources }
        val target = configured(server)
        ApiV1.rejectUnknown(body, setOf("action", "resource"))
        val action = ApiV1.enumValue<TxAdminService.ResourceAction>(body, "action", required = true)!!
        val resource = ApiV1.text(body, "resource", required = action != TxAdminService.ResourceAction.REFRESH)
        writeLimit(principal)
        log.info("API token {} ({}): txAdmin {} {} {}", principal.tokenId, principal.displayPrefix, target.key, action, resource)
        result(txAdminService.resourceCommand(target, action, resource, owner(principal)))
    }

    @PostMapping("/{server}/console")
    fun consoleCommand(
        authentication: Authentication,
        @PathVariable server: String,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireRight(principal, "txAdmin Konsole benutzen (Testserver)") { it.useConsole }
        val target = configured(server)
        ApiV1.rejectUnknown(body, setOf("command"))
        val command = ApiV1.text(body, "command", required = true)!!
        if (command.length > MAX_COMMAND) throw ApiV1.invalid("command", "höchstens $MAX_COMMAND Zeichen")
        writeLimit(principal)
        log.info("API token {} ({}): txAdmin {} console command", principal.tokenId, principal.displayPrefix, target.key)
        result(txAdminService.consoleCommand(target, command, owner(principal)))
    }

    /**
     * `{action: start|stop|restart, confirmName}` — Stoppen und Neustart werfen alle Spieler raus und verlangen wie
     * im Browser den Servernamen als `confirmName`.
     */
    @PostMapping("/{server}/server")
    fun serverControl(
        authentication: Authentication,
        @PathVariable server: String,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireRight(principal, "txAdmin Server steuern (Testserver)") { it.control }
        val target = configured(server)
        ApiV1.rejectUnknown(body, setOf("action", "confirmName"))
        val action = ApiV1.text(body, "action", required = true)!!.lowercase()
        if (action !in setOf("start", "stop", "restart")) throw ApiV1.invalid("action", "start, stop oder restart")
        if (action != "start" && !ConfirmName.matches(ApiV1.text(body, "confirmName", required = false), target.name)) {
            throw ApiRequestException(400, "CONFIRM_NAME", ConfirmName.mismatch(target.name),
                mapOf("expected" to target.name))
        }
        writeLimit(principal)
        log.info("API token {} ({}): txAdmin {} Server {}", principal.tokenId, principal.displayPrefix, target.key, action)
        val by = owner(principal)
        result(when (action) {
            "start" -> txAdminService.startServer(target, by)
            "stop" -> txAdminService.stopServer(target, by)
            else -> txAdminService.restartServer(target, by)
        })
    }

    private fun testServer(key: String): GameServer =
        servers.find(ServerKey.parse(key))?.takeUnless { it.isLive }
            ?: throw ApiRequestException(404, "UNKNOWN_SERVER", "Keinen Testserver „$key“ gefunden. GET /api/v1/txadmin/servers nennt die Server.")

    private fun configured(key: String): GameServer {
        val server = testServer(key)
        if (!txAdminService.isConfigured(server)) {
            throw ApiRequestException(422, "NOT_CONFIGURED", "Für ${server.name} ist kein txAdmin-Zugang eingerichtet.")
        }
        return server
    }

    private fun requireRight(principal: ApiPrincipal, label: String, right: (TxAdminRights) -> Boolean) =
        ApiV1.requireRight(principal, label) { right(TxAdminRights.of(it, GameServerKind.TEST)) }

    private fun requireLogs(principal: ApiPrincipal) =
        requireRight(principal, "txAdmin Logs ansehen (Testserver)") { it.viewLogs }

    private fun writeLimit(principal: ApiPrincipal) {
        rateLimiter.tryAcquire("txadmin:${principal.tokenId}", WRITES_PER_MINUTE, ApiV1.MINUTE_SECONDS)?.let { retry ->
            throw ApiV1.rateLimited(retry, "Höchstens $WRITES_PER_MINUTE txAdmin-Befehle je Minute. In $retry s erneut versuchen.")
        }
    }

    private fun owner(principal: ApiPrincipal): User = ApiV1.owner(webUserRepository, principal).user

    /** txAdmin lehnt ab → 422 mit der Meldung, sonst 200. */
    private fun result(r: ActionResult): Map<String, Any?> {
        if (!r.success) throw ApiRequestException(422, "TXADMIN_REJECTED", r.message)
        return linkedMapOf("success" to true, "message" to r.message)
    }

    companion object {
        const val MAX_CONSOLE_CHARS = 100_000
        const val MAX_COMMAND = 2_000
        const val WRITES_PER_MINUTE = 20
    }
}
