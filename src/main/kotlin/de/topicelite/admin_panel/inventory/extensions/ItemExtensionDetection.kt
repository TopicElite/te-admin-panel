package de.topicelite.admin_panel.inventory.extensions

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.inventory.BridgeItemStore
import de.topicelite.admin_panel.time.SystemTime
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * State of a resource as `GetResourceState` reports it (`started`, `stopped`, `missing` …), its folder relative to
 * the resources folder ([paths], `[ox]/ox_inventory`) and when te_bridge reported it ([scannedAt], UTC).
 */
data class ResourceDetection(
    val states: Map<String, String>,
    val scannedAt: LocalDateTime?,
    val paths: Map<String, String> = emptyMap(),
) {
    fun state(resource: String): String? = states[resource]
    fun running(resource: String): Boolean = states[resource] == "started" || states[resource] == "starting"
}

/**
 * Which resources of the item extensions run on a server. te_bridge answers through the game database, like for
 * the items (`te_bridge/server/items/resources.lua`): at its start and on the action `resources.scan` it writes
 * `GetResourceState` of every watched resource into `te_bridge_state` (`resources.state` and `resources.paths` as JSON,
 * `resources.scanned_at` as epoch seconds).
 * The panel writes the list to watch (`resources.watch`), so new extensions need no new bridge.
 */
@Service
class ItemExtensionDetection(
    private val databases: GameDatabases,
    private val extensions: ItemExtensions,
) {
    private val mapper = jacksonObjectMapper()

    /** The last report of te_bridge, `null` without game database, tables or report. */
    fun read(server: GameServer): ResourceDetection? {
        val db = databases.of(server) ?: return null
        val state = db.inTransaction { conn ->
            if (BridgeItemStore.missingTables(conn).any { '.' !in it }) null else BridgeItemStore.state(conn)
        } ?: return null
        val states = objectOf(state[STATE]) ?: return null
        return ResourceDetection(states, scannedAt(state[STATE_SCANNED_AT]), objectOf(state[STATE_PATHS]).orEmpty())
    }

    private fun objectOf(json: String?): Map<String, String>? = json?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        ?.takeIf { it.isObject }
        ?.properties()?.associate { (k, v) -> k to v.asText() }

    /** Asks te_bridge to report again; the id of the action, `null` without game database or tables. */
    fun request(server: GameServer, actor: String): Int? {
        val db = databases.of(server) ?: return null
        return db.inTransaction { conn ->
            if (BridgeItemStore.missingTables(conn).any { '.' !in it }) return@inTransaction null
            BridgeItemStore.setState(conn, STATE_WATCH, extensions.watchedResources.joinToString(","))
            BridgeItemStore.enqueue(conn, AREA, ACTION_SCAN, actor)
        }
    }

    /**
     * Defaults for the form from what runs: an extension is suggested when its resource runs; of two that conflict
     * the one with its own script wins (esx_basicneeds before the consumption of ox_inventory). Without a report
     * the defaults of the register.
     */
    fun suggestion(detection: ResourceDetection?): Set<String> {
        if (detection == null) return extensions.all.filter { it.enabledByDefault }.map { it.key }.toSet()
        val running = extensions.all.filter { detection.running(it.resource) }
        val withScript = running.filter { it.target is ItemExtensionTarget.File }.map { it.key }.toSet()
        return running.filter { ext -> ext.key in withScript || ext.conflicts.none { it in withScript } }.map { it.key }.toSet()
    }

    companion object {
        const val AREA = "resources"
        const val ACTION_SCAN = "scan"
        const val STATE = "resources.state"
        const val STATE_SCANNED_AT = "resources.scanned_at"
        const val STATE_PATHS = "resources.paths"

        /** Older bridges wrote the time as text in UTC. */
        private val LEGACY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'")

        /** `resources.scanned_at`: epoch seconds, or the text of an older bridge; `null` when neither. */
        fun scannedAt(value: String?): LocalDateTime? {
            val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            v.toLongOrNull()?.let { return SystemTime.fromInstant(Instant.ofEpochSecond(it)) }
            return runCatching { LocalDateTime.parse(v, LEGACY_TIME) }.getOrNull()
        }
        const val STATE_WATCH = "resources.watch"
    }
}
