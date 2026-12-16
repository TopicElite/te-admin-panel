package de.topicelite.admin_panel.gameserver

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue

/** A resource te_bridge reported as started (`te_bridge/server/status/running.lua`), with the version of its manifest. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class RunningResource(val name: String = "", val version: String? = null)

/** Reads and writes the list stored in `game_server.resources`; the schema mapping picks profiles by it. */
object RunningResources {
    private val mapper = jacksonObjectMapper()
    private const val MAX_RESOURCES = 2000
    private val NAME = Regex("""^[A-Za-z0-9_.\[\]-]{1,100}$""")

    /** The list from the `resources` field of the health answer; null when the bridge sent none (older bridge). */
    fun fromHealth(value: Any?): List<RunningResource>? {
        val rows = value as? List<*> ?: return null
        return rows.asSequence()
            .mapNotNull { it as? Map<*, *> }
            .mapNotNull { row ->
                val name = row["name"]?.toString()?.trim()?.takeIf(NAME::matches) ?: return@mapNotNull null
                RunningResource(name, row["version"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.take(40))
            }
            .distinctBy { it.name }
            .take(MAX_RESOURCES)
            .toList()
    }

    fun write(list: List<RunningResource>?): String? = list?.let { mapper.writeValueAsString(it) }

    /** `null` when nothing is stored (no report yet) or the stored text is unreadable. */
    fun read(json: String?): List<RunningResource>? {
        if (json.isNullOrBlank()) return null
        return runCatching { mapper.readValue<List<RunningResource>>(json) }.getOrNull()
    }
}
