package de.topicelite.admin_panel.gameserver

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import de.topicelite.admin_panel.gameserver.files.RelativePath

/**
 * A resource te_bridge reported as started (`te_bridge/server/status/running.lua`), with the version of its manifest.
 * [bridgeMin] = its manifest entry `te_bridge_min`, [compatible] = false when the running te_bridge is older than that;
 * both `null` from a bridge that does not check (and not written then, so the stored list stays as before).
 * [folder] = path below the server's resources folder (`[te]/te_garage`), for one-click updates; `null` from an older
 * bridge or for a resource outside of the resources folder.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
data class RunningResource(
    val name: String = "",
    val version: String? = null,
    val bridgeMin: String? = null,
    val compatible: Boolean? = null,
    val folder: String? = null,
)

/** Reads and writes the list stored in `game_server.resources`; the schema mapping picks profiles by it. */
object RunningResources {
    private val mapper = jacksonObjectMapper()
    private const val MAX_RESOURCES = 2000
    private const val MAX_TEXT = 40
    private const val MAX_FOLDER = 255
    internal val NAME = Regex("""^[A-Za-z0-9_.\[\]-]{1,100}$""")

    /** The list from the `resources` field of the health answer; null when the bridge sent none (older bridge). */
    fun fromHealth(value: Any?): List<RunningResource>? {
        val rows = value as? List<*> ?: return null
        return rows.asSequence()
            .mapNotNull { it as? Map<*, *> }
            .mapNotNull { row ->
                val name = row["name"]?.toString()?.trim()?.takeIf(NAME::matches) ?: return@mapNotNull null
                RunningResource(
                    name = name,
                    version = text(row["version"]),
                    bridgeMin = text(row["bridgeMin"]),
                    compatible = row["compatible"] as? Boolean,
                    folder = folder(row["folder"]),
                )
            }
            .distinctBy { it.name }
            .take(MAX_RESOURCES)
            .toList()
    }

    /** Only a plain relative path: it is opened below the resources folder later, never trusted as it comes. */
    private fun folder(value: Any?): String? {
        val text = value?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_FOLDER } ?: return null
        return runCatching { RelativePath.parse(text) }.getOrNull()?.takeIf { !it.isRoot }?.toString()
    }

    private fun text(value: Any?): String? = value?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TEXT)

    fun write(list: List<RunningResource>?): String? = list?.let { mapper.writeValueAsString(it) }

    /** `null` when nothing is stored (no report yet) or the stored text is unreadable. */
    fun read(json: String?): List<RunningResource>? {
        if (json.isNullOrBlank()) return null
        return runCatching { mapper.readValue<List<RunningResource>>(json) }.getOrNull()
    }
}
