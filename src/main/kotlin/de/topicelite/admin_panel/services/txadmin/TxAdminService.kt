package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.CharacterLinks
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import de.topicelite.admin_panel.modules.PanelModules
import org.springframework.context.event.EventListener
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.entities.TxAdminActionLog
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.TxAdminActionType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.TxAdminActionLogRepository
import de.topicelite.admin_panel.services.txadmin.TxAdminClient.ActionResult
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionalEventListener
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

/**
 * Controls the configured FXServers through their txAdmin (not through `systemctl`, which would restart
 * txAdmin too): server, restart schedule, resources, live console and logs. Every triggering action is
 * written to `tx_admin_action_log`.
 *
 * **The controller checks the rights**, with one exception: resources cannot be controlled on live
 * servers **at all** ([resourceCommand]), only through the console.
 */
@BelongsToModule("txadmin")
@Service
class TxAdminService(
    private val connections: GameServerConnections,
    private val actionLogRepository: TxAdminActionLogRepository,
    fiveMUserRepository: FiveMUserRepository,
    characters: GameCharacterRepository,
) {
    private val logger = LoggerFactory.getLogger(TxAdminService::class.java)
    private val mapper = jacksonObjectMapper()
    private val players = TxAdminPlayers(fiveMUserRepository, characters, mapper)

    private class Session(val client: TxAdminClient, val hub: TxAdminLiveHub)

    /** One session per server ([GameServer.id]), replaced as soon as its credentials change. */
    private val sessions = ConcurrentHashMap<Long, Session>()

    @Volatile private var watchdogTicks = 0

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class OnlinePlayer(val id: Int = 0, val name: String = "", val ping: Int = 0)

    data class ResourceInfo(
        val name: String,
        val status: String,
        val group: String,
        val version: String,
        val author: String,
        val description: String,
    )

    /** Resource actions as txAdmin expects them under `/fxserver/commands`. */
    enum class ResourceAction(val txAction: String, val logType: TxAdminActionType) {
        START("start_res", TxAdminActionType.RESOURCE_START),
        STOP("stop_res", TxAdminActionType.RESOURCE_STOP),
        ENSURE("ensure_res", TxAdminActionType.RESOURCE_ENSURE),
        RESTART("restart_res", TxAdminActionType.RESOURCE_RESTART),
        REFRESH("refresh_res", TxAdminActionType.RESOURCE_REFRESH),
    }

    /**
     * Player list for the confirmation dialog. [namesHidden] = the FXServer only returns placeholders (then
     * only [count] is reliable); [source] is `panel` or `fxserver`.
     */
    data class PlayerList(
        val players: List<OnlinePlayer>,
        val count: Int,
        val namesHidden: Boolean,
        val source: String,
    )

    /** A row of the player list under "Control". [charIdentifier] = `char{n}:{hash}` or `null`. */
    data class OnlinePlayerRow(
        val id: Int,
        val playerName: String,
        val username: String,
        val discordId: String,
        val charIdentifier: String?,
        val charName: String?,
    ) {
        /** Character file (`CharacterLinks`), `null` without an identifier. */
        val charPath: String? get() = CharacterLinks.view(charIdentifier)
    }

    /** Older server log entries; [boundary] = true means there is nothing before them. */
    data class ServerLogPage(val boundary: Boolean, val log: List<TxAdminLiveHub.ServerLogEntry>)

    fun isConfigured(server: GameServer): Boolean = connections.txAdmin(server).isConfigured

    private fun session(server: GameServer): Session {
        val connection = connections.txAdmin(server)
        return sessions.compute(server.id!!) { _, current ->
            if (current != null && current.client.connection == connection) return@compute current
            current?.hub?.shutdown()
            val client = TxAdminClient(connection)
            Session(client, TxAdminLiveHub(client))
        }!!
    }

    private fun client(server: GameServer): TxAdminClient = session(server).client

    private fun hub(server: GameServer): TxAdminLiveHub = session(server).hub

    @TransactionalEventListener(fallbackExecution = true)
    fun onServerChanged(event: GameServerChangedEvent) {
        sessions.remove(event.serverId)?.hub?.shutdown()
    }

    /** Module off: close all live connections; the first page after switching on opens them again. */
    @EventListener
    fun onModuleToggled(event: ModuleToggledEvent) {
        if (event.key != PanelModules.TXADMIN.key || event.enabled) return
        sessions.keys.toList().forEach { sessions.remove(it)?.hub?.shutdown() }
    }

    /** Throws with the reason when the login fails; for the connection test of the settings page. */
    fun testLogin(server: GameServer) {
        TxAdminClient(connections.txAdmin(server)).sessionCookie()
    }

    fun status(server: GameServer): TxAdminLiveHub.StatusView = hub(server).status()

    fun serverStartedAt(server: GameServer): java.time.Instant? =
        if (isConfigured(server)) hub(server).serverStartedAt() else null

    fun consoleTail(server: GameServer, maxChars: Int): String = hub(server).consoleTail(maxChars)

    fun serverLogTail(server: GameServer, maxEntries: Int): List<TxAdminLiveHub.ServerLogEntry> =
        hub(server).serverLogTail(maxEntries)

    fun subscribe(server: GameServer, console: Boolean, serverLog: Boolean): SseEmitter =
        hub(server).subscribe(console, serverLog)

    fun onlinePlayers(server: GameServer): PlayerList = players.onlinePlayers(server)

    fun onlinePlayerRows(): List<OnlinePlayerRow> = players.onlinePlayerRows()

    fun startServer(server: GameServer, by: User?): ActionResult =
        control(server, "start", TxAdminActionType.SERVER_START, by)

    fun stopServer(server: GameServer, by: User?): ActionResult =
        control(server, "stop", TxAdminActionType.SERVER_STOP, by)

    fun restartServer(server: GameServer, by: User?): ActionResult =
        control(server, "restart", TxAdminActionType.SERVER_RESTART, by)

    private fun control(server: GameServer, action: String, type: TxAdminActionType, by: User?): ActionResult {
        logger.info("txAdmin {}: '{}' requested by {}", server.key, action, by?.username)
        val result = client(server).postAction("/fxserver/controls", mapOf("action" to action))
        return record(server, type, null, result, by)
    }

    /** Skips the next scheduled restart ([skip] = true) or enables it again. */
    fun setNextSkip(server: GameServer, skip: Boolean, by: User?): ActionResult {
        val result = client(server)
            .postAction("/fxserver/schedule", mapOf("action" to "setNextSkip", "parameter" to skip))
        val type = if (skip) TxAdminActionType.SCHEDULE_SKIP else TxAdminActionType.SCHEDULE_UNSKIP
        return record(server, type, null, result, by)
    }

    /**
     * One-off restart at [time] in the **system time zone** (`time/SystemTime`).
     *
     * txAdmin reads `"HH:MM"` in the server's local time, which is UTC, so the time-zone-free relative
     * form `"+minutes"` is always sent.
     */
    fun scheduleOnce(server: GameServer, time: LocalTime, by: User?): ActionResult {
        val minutes = minutesUntil(time, ZonedDateTime.now(SystemTime.zone()))
        val label = "%02d:%02d".format(time.hour, time.minute)

        if (minutes !in 1..MAX_SCHEDULE_MINUTES) {
            return record(server, TxAdminActionType.SCHEDULE_ONCE, label,
                ActionResult(false, "Die Uhrzeit muss mindestens eine Minute in der Zukunft liegen.", UiMessage("txadmin.schedule.too-soon")), by)
        }
        val raw = client(server)
            .postAction("/fxserver/schedule", mapOf("action" to "setNextTempSchedule", "parameter" to "+$minutes"))
        return record(server, TxAdminActionType.SCHEDULE_ONCE, label, translateScheduleConflict(raw, label), by)
    }

    /** txAdmin gives the regular restart in server time (UTC), useless here, so it is converted. */
    private fun translateScheduleConflict(raw: ActionResult, label: String): ActionResult =
        if (!raw.success && raw.message.startsWith("You already have one restart scheduled")) {
            ActionResult(false, "Vor $label Uhr steht schon ein regulärer Restart an. Ein einmaliger Restart lässt sich nur davor setzen.",
                UiMessage("txadmin.schedule.regular-first", label))
        } else raw

    fun resources(server: GameServer): List<ResourceInfo> =
        LegacyResourcePage.parse(client(server).getLegacyPage("/legacy/resources"), mapper)

    /**
     * Resource command. **Test servers only**: on live servers resources are controlled only through the
     * console. [resource] must be in the current list: never pass free text on to txAdmin.
     */
    fun resourceCommand(server: GameServer, action: ResourceAction, resource: String?, by: User?): ActionResult {
        val target = if (action == ResourceAction.REFRESH) null else resource?.trim()
        resourceRejection(server, action, target)?.let { return record(server, action.logType, target, it, by) }
        logger.info("txAdmin {}: {} {} requested by {}", server.key, action, target, by?.username)
        val result = client(server)
            .postAction("/fxserver/commands", mapOf("action" to action.txAction, "parameter" to (target ?: "")))
        return record(server, action.logType, target, result, by)
    }

    /** Why the command does not go out, or `null`. */
    private fun resourceRejection(server: GameServer, action: ResourceAction, target: String?): ActionResult? {
        if (server.isLive) {
            return ActionResult(false, "Resources auf einem Live-Server lassen sich nur über die Konsole steuern.",
                UiMessage("txadmin.resources.live-only-console"))
        }
        if (action == ResourceAction.REFRESH) return null
        val known = try {
            resources(server).any { it.name == target }
        } catch (e: Exception) {
            return ActionResult(false, e.message ?: "Resource-Liste nicht abrufbar.", TxAdminException.uiOf(e, "txadmin.resources.unavailable"))
        }
        if (target.isNullOrBlank() || !known) {
            return ActionResult(false, "Unbekannte Resource '$target'.", UiMessage("txadmin.resources.unknown", target ?: ""))
        }
        return null
    }

    /**
     * Console command via Socket.io (`consoleCommand`, needs the txAdmin right `console.write`). Arbitrary
     * code execution on the server, so it is logged **before** sending. txAdmin does not acknowledge the
     * command; its effect shows up in the console afterwards.
     */
    fun consoleCommand(server: GameServer, command: String, by: User?): ActionResult {
        val cmd = command.replace(LINE_BREAKS, " ").trim()
        if (cmd.isEmpty()) return ActionResult(false, "Leerer Befehl.", UiMessage("txadmin.console.empty"))
        // txAdmin drops a command of an account without `console.write` without a word: check first,
        // with a fresh login, so a right granted in txAdmin a moment ago counts.
        if (consoleWritable(server) == false && consoleWritable(server, fresh = true) == false) {
            logger.warn("txAdmin {}: console command by {} refused, the panel's txAdmin account lacks console.write", server.key, by?.username)
            return record(server, TxAdminActionType.CONSOLE_COMMAND, cmd, noConsoleWrite(server), by)
        }
        logger.info("txAdmin {}: console command by {}: {}", server.key, by?.username, cmd)
        val entry = actionLogRepository.save(TxAdminActionLog(
            server = server, action = TxAdminActionType.CONSOLE_COMMAND, target = cmd,
            success = false, message = StoredText.of("txadmin.log.sending"), createdBy = by,
        ))
        val result = try {
            hub(server).emit("consoleCommand", cmd)
            ActionResult(true, "Befehl gesendet.", UiMessage("txadmin.console.sent"))
        } catch (e: Exception) {
            ActionResult(false, "Befehl nicht gesendet: ${e.message}", UiMessage("txadmin.console.failed", (e as? TxAdminException)?.ui ?: e.message ?: ""))
        }
        entry.success = result.success
        entry.message = logText(result)
        actionLogRepository.save(entry)
        return result
    }

    /**
     * May the panel's txAdmin account send console commands on [server] (`console.write`)? `false` only
     * when txAdmin says so; `null` = unknown (txAdmin unreachable or names no rights) — then the command goes out.
     */
    fun consoleWritable(server: GameServer, fresh: Boolean = false): Boolean? =
        try {
            client(server).allows(CONSOLE_WRITE, fresh)
        } catch (e: Exception) {
            logger.debug("txAdmin {}: rights of the account not readable: {}", server.key, e.message)
            null
        }

    private fun noConsoleWrite(server: GameServer) = ActionResult(false,
        "Das txAdmin-Konto des Panels darf auf ${server.name} keine Befehle senden (txAdmin-Recht „Console: Write“ fehlt).",
        UiMessage("txadmin.console.no-permission", server.name))

    /** txAdmin's own system log (`console`) or action log (`action`); needs `txadmin.log.view`. */
    fun systemLog(server: GameServer, scope: String): String {
        if (scope != "console" && scope != "action") throw TxAdminException(UiMessage("txadmin.log.unknown"), "Unknown log.")
        val json = requireNoError(client(server).getApi("/systemLog/$scope"))
        // ANSI colours stay in; the browser renders them.
        return json.path("data").asText("")
    }

    /** Older server log entries before the timestamp [ref] (13-digit epoch ms). */
    fun serverLogOlder(server: GameServer, ref: Long): ServerLogPage {
        val json = requireNoError(client(server)
            .getApi("/serverLog/partial?dir=older&ref=" + URLEncoder.encode(ref.toString(), StandardCharsets.UTF_8)))
        // txAdmin really spells the field "boundry".
        return ServerLogPage(json.path("boundry").asBoolean(true), json.path("log").map { TxAdminLiveHub.ServerLogEntry.of(it) })
    }

    private fun requireNoError(json: JsonNode): JsonNode {
        json.path("error").asText("").takeIf { it.isNotBlank() }?.let { throw IllegalStateException(it) }
        return json
    }

    fun actionLog(server: GameServer): List<TxAdminActionLog> =
        actionLogRepository.findTop200ByServerIdOrderByCreatedAtDesc(server.id!!)

    /** The log row shows in the reader's language: the token of [ActionResult.ui], else the plain text. */
    private fun logText(result: ActionResult): String = result.ui?.let { StoredText.of(it) } ?: result.message

    private fun record(server: GameServer, type: TxAdminActionType, target: String?, result: ActionResult, by: User?): ActionResult {
        try {
            actionLogRepository.save(TxAdminActionLog(
                server = server, action = type, target = target,
                success = result.success, message = logText(result), createdBy = by,
            ))
        } catch (e: Exception) {
            logger.error("txAdmin log could not be written: {}", e.message)
        }
        return result
    }

    /** Keeps the live connections alive or closes unused ones; keepalive to the browsers every fourth run. */
    @Scheduled(fixedDelay = WATCHDOG_INTERVAL_MS)
    fun watchdog() {
        val keepalive = (++watchdogTicks % KEEPALIVE_EVERY_TICKS) == 0
        sessions.values.forEach {
            try { it.hub.watchdog(keepalive) } catch (e: Exception) { logger.debug("txAdmin-Watchdog: {}", e.message) }
        }
    }

    @PreDestroy
    fun shutdown() {
        sessions.values.forEach { it.hub.close() }
    }

    companion object {
        private const val WATCHDOG_INTERVAL_MS = 5_000L
        /** 4 × 5 s = keepalive every 20 s. */
        private const val KEEPALIVE_EVERY_TICKS = 4
        /** One day minus one minute: a one-off restart cannot be scheduled further ahead. */
        private const val MAX_SCHEDULE_MINUTES = 24 * 60L - 1
        private val LINE_BREAKS = Regex("[\\r\\n]+")
        /** txAdmin right for console commands. */
        const val CONSOLE_WRITE = "console.write"

        /**
         * Minutes from [now] to the next [time] (truncated to minutes). If the time has already passed today,
         * tomorrow is meant (as in txAdmin itself).
         */
        internal fun minutesUntil(time: LocalTime, now: ZonedDateTime): Long {
            val start = now.truncatedTo(ChronoUnit.MINUTES)
            var target = start.with(time.truncatedTo(ChronoUnit.MINUTES))
            if (!target.isAfter(start)) target = target.plusDays(1)
            return Duration.between(start, target).toMinutes()
        }
    }
}
