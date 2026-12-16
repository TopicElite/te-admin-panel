package de.topicelite.admin_panel.gameserver

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue

/**
 * One area of the te_bridge integrations as the bridge reported it in its health answer: which script it
 * uses right now and why. [mode]: `auto`, `fixed`, `custom` (export:/event:) or `none`; [fallback] = the
 * built-in fallback answers; [problem] = why the setting does not work (e.g. the script is not started);
 * [functions] = the optional functions of the area the provider has (empty from an older bridge).
 * Shown under Settings → Servers as "Detected in game"; nobody edits it in the panel.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class DetectedIntegration(
    val area: String = "",
    val side: String? = null,
    val setting: String? = null,
    val mode: String? = null,
    val provider: String? = null,
    val resource: String? = null,
    val version: String? = null,
    val fallback: Boolean = false,
    val problem: String? = null,
    val functions: List<String> = emptyList(),
) {
    /** The area does nothing: neither a script nor a fallback answers. */
    val off: Boolean get() = provider == null
}

/** Reads and writes the list stored in `game_server.integrations`. */
object DetectedIntegrations {
    private val mapper = jacksonObjectMapper()
    private const val MAX_AREAS = 100
    private const val MAX_TEXT = 200
    private const val MAX_FUNCTIONS = 50
    private val STASH_FUNCTIONS = listOf("registerStash", "openStash", "clearStash")

    /** The list from the `integrations` field of the health answer; null when the bridge sent none (older bridge). */
    fun fromHealth(value: Any?): List<DetectedIntegration>? {
        val rows = value as? List<*> ?: return null
        return rows.asSequence()
            .mapNotNull { it as? Map<*, *> }
            .mapNotNull { row ->
                val area = text(row["area"]) ?: return@mapNotNull null
                DetectedIntegration(
                    area = area,
                    side = text(row["side"]),
                    setting = text(row["setting"]),
                    mode = text(row["mode"]),
                    provider = text(row["provider"]),
                    resource = text(row["resource"]),
                    version = text(row["version"]),
                    fallback = row["fallback"] == true,
                    problem = text(row["problem"]),
                    functions = (row["functions"] as? List<*>).orEmpty().mapNotNull(::text).take(MAX_FUNCTIONS),
                )
            }
            .take(MAX_AREAS)
            .toList()
    }

    /**
     * Whether the inventory in use has stashes (te_bridge area `inventory`); null when the bridge never
     * reported it (not connected yet, or a bridge older than the `functions` field).
     */
    fun stashSupport(list: List<DetectedIntegration>): Boolean? {
        val inventory = list.firstOrNull { it.area == "inventory" } ?: return null
        if (inventory.off) return false
        if (inventory.functions.isEmpty()) return null
        return inventory.functions.containsAll(STASH_FUNCTIONS)
    }

    fun write(list: List<DetectedIntegration>?): String? = list?.let { mapper.writeValueAsString(it) }

    /** Empty when nothing is stored or the stored text is unreadable. */
    fun read(json: String?): List<DetectedIntegration> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { mapper.readValue<List<DetectedIntegration>>(json) }.getOrDefault(emptyList())
    }

    private fun text(value: Any?): String? = value?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TEXT)
}
