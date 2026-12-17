package de.topicelite.admin_panel.gameserver

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import java.net.URI

/**
 * A newer release of a running resource, as te_bridge found it in the `versions.json` of the releases
 * (field `updates` of its health answer). [url] is the release page, [bridgeMin] the te_bridge the new version needs.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
data class ResourceUpdate(
    val name: String = "",
    val running: String = "",
    val latest: String = "",
    val url: String? = null,
    val bridgeMin: String? = null,
)

/** Reads and writes the list stored in `game_server.resource_updates`. */
object ResourceUpdates {
    private val mapper = jacksonObjectMapper()
    private const val MAX_UPDATES = 200
    private const val MAX_VERSION = 40
    private const val MAX_URL = 300

    /**
     * The list from the `updates` field of the health answer; null when the bridge sent none (older bridge or
     * update check switched off there). Links other than `https://github.com/…` are dropped: the panel renders them.
     */
    fun fromHealth(value: Any?): List<ResourceUpdate>? {
        val rows = value as? List<*> ?: return null
        return rows.asSequence()
            .mapNotNull { it as? Map<*, *> }
            .mapNotNull { row ->
                val name = row["name"]?.toString()?.trim()?.takeIf(RunningResources.NAME::matches) ?: return@mapNotNull null
                val running = version(row["running"]) ?: return@mapNotNull null
                val latest = version(row["latest"]) ?: return@mapNotNull null
                ResourceUpdate(name, running, latest, githubUrl(row["url"]), version(row["bridgeMin"]))
            }
            .distinctBy { it.name }
            .take(MAX_UPDATES)
            .toList()
    }

    fun write(list: List<ResourceUpdate>?): String? = list?.let { mapper.writeValueAsString(it) }

    /** `null` when nothing is stored (no report yet, older bridge) or the stored text is unreadable. */
    fun read(json: String?): List<ResourceUpdate>? {
        if (json.isNullOrBlank()) return null
        return runCatching { mapper.readValue<List<ResourceUpdate>>(json) }.getOrNull()
    }

    private fun version(value: Any?): String? =
        value?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_VERSION }

    private fun githubUrl(value: Any?): String? {
        val text = value?.toString()?.trim()?.takeIf { it.length <= MAX_URL } ?: return null
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        return text.takeIf { uri.scheme == "https" && uri.host == "github.com" && uri.userInfo == null && uri.port == -1 }
    }
}
