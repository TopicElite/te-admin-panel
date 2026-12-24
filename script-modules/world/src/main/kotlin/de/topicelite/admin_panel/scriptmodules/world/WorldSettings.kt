package de.topicelite.admin_panel.scriptmodules.world

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.services.fivem.FiveMMySQLService
import de.topicelite.admin_panel.configchannel.ConfigNotifier
import org.springframework.stereotype.Service

/**
 * Settings of te_world that the owner switches in the panel. Same keys and checks as `te_world/shared/rules.lua`
 * (`EDITABLE`).
 *
 * [populationEnabled] = te_world sets density, traffic and the AI services; off = it leaves them alone.
 * [changedInPanel] = keys with a value from the panel; the others come from `config.lua` of te_world.
 * [available] = false: the table `te_world_settings` is missing (te_world older or not restarted yet) — then the
 * page shows today's behaviour (on) and nothing can be saved.
 */
data class WorldSettings(
    val populationEnabled: Boolean = true,
    val changedInPanel: Set<String> = emptySet(),
    val available: Boolean = true,
) {
    fun changed(key: String): Boolean = key in changedInPanel

    companion object {
        const val POPULATION_ENABLED = "population.enabled"

        /** Effective settings from the rows of `te_world_settings` (key → panel value ?: file value). */
        fun of(values: Map<String, JsonNode>, changedInPanel: Set<String>): WorldSettings = WorldSettings(
            // te_world treats anything but `true` as off (TeWorldRules.apply).
            populationEnabled = values[POPULATION_ENABLED]?.let { it.isBoolean && it.asBoolean() } ?: false,
            changedInPanel = changedInPanel,
        )
    }
}

/**
 * Reads and writes `te_world_settings` in the game database. The panel writes the column `panel_value` directly and
 * then tells te_bridge ([ConfigNotifier], block `te_world/settings`); te_world reads the column on that notice, keeps
 * the file value for anything it refuses and compares again every few minutes in case a notice got lost. A value
 * equal to the file value is stored as NULL, so a later change in `config.lua` counts again.
 */
@Service
class WorldSettingsService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val notifier: ConfigNotifier,
) {
    private val mapper = jacksonObjectMapper()

    /** `null` = game database not reachable. */
    fun read(): WorldSettings? {
        val exists = fiveMMySQLService.onQuery(
            "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'te_world_settings'"
        ) { rs -> rs.next() && rs.getInt(1) == 1 } ?: return null
        if (!exists) return WorldSettings(available = false)
        data class Row(val name: String, val file: JsonNode?, val panel: JsonNode?)
        val rows = fiveMMySQLService.onQuery("SELECT name, file_value, panel_value FROM te_world_settings") { rs ->
            buildList<Row> { while (rs.next()) add(Row(rs.getString("name"), parse(rs.getString("file_value")), parse(rs.getString("panel_value")))) }
        } ?: return null
        val values = rows.mapNotNull { r -> (r.panel ?: r.file)?.let { r.name to it } }.toMap()
        return WorldSettings.of(values, rows.filter { it.panel != null }.map { it.name }.toSet())
    }

    /** Stores the switch as panel value (equal to the file value = NULL). → false when the database is not reachable. */
    fun savePopulationEnabled(enabled: Boolean, actor: String): Boolean {
        val file = fiveMMySQLService.onQueryPrepared("SELECT file_value FROM te_world_settings WHERE name = ?", WorldSettings.POPULATION_ENABLED) { rs ->
            if (rs.next()) parse(rs.getString("file_value")) else null
        }
        val node = mapper.valueToTree<JsonNode>(enabled)
        val panelValue = if (file == node) null else mapper.writeValueAsString(node)
        val saved = fiveMMySQLService.onUpdatePreparedCount(
            """INSERT INTO te_world_settings (name, panel_value, updated_by) VALUES (?, ?, ?)
               ON DUPLICATE KEY UPDATE panel_value = VALUES(panel_value), updated_by = VALUES(updated_by)""",
            WorldSettings.POPULATION_ENABLED, panelValue, actor.take(100),
        ) >= 0
        if (saved) notifier.notifyCurrent(RESOURCE, BLOCK, actor)
        return saved
    }

    private companion object {
        const val RESOURCE = "te_world"
        const val BLOCK = "settings"
    }

    private fun parse(json: String?): JsonNode? =
        json?.let { runCatching { mapper.readTree(it) }.getOrNull() }?.takeUnless { it.isNull || it.isMissingNode }
}
