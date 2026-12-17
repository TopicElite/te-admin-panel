package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.databind.ObjectMapper
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.txadmin.TxAdminService.ResourceInfo
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Resource list from txAdmin's legacy page `/legacy/resources`. txAdmin 8.1.1 has **no** JSON route for it;
 * the result of `txaReportResources` is embedded in the page as Base64 JSON (`JSON.parse(atob(`…`))`). If the
 * page changes with a txAdmin update, this fails with a clear message instead of silently showing an empty list.
 */
internal object LegacyResourcePage {
    private val RESOURCES_EMBED = Regex("atob\\(`([A-Za-z0-9+/=]+)`\\)")

    fun parse(html: String, mapper: ObjectMapper): List<ResourceInfo> {
        val encoded = RESOURCES_EMBED.find(html)?.groupValues?.get(1) ?: throw unreadable(html)
        val groups = mapper.readTree(String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8))
        return groups.flatMap { group ->
            val subPath = group.path("subPath").asText("")
            group.path("resources").map { r ->
                ResourceInfo(
                    name = r.path("name").asText(""),
                    status = r.path("status").asText(""),
                    group = subPath,
                    version = r.path("version").asText("").removeSurrounding("(", ")"),
                    author = r.path("author").asText(""),
                    description = r.path("description").asText(""),
                )
            }
        }.sortedWith(compareBy({ it.group.lowercase() }, { it.name.lowercase() }))
    }

    private fun unreadable(html: String): TxAdminException = when {
        html.contains("only available when the server is running") -> TxAdminException(
            UiMessage("txadmin.resources.not-running"), "Die Resource-Liste gibt es nur, solange der Server läuft.")
        html.contains("Couldn't load the resources list") -> TxAdminException(
            UiMessage("txadmin.resources.load-failed"), "txAdmin konnte die Resource-Liste nicht laden (Server antwortet nicht?).")
        else -> TxAdminException(
            UiMessage("txadmin.resources.unreadable"), "Resource-Liste nicht lesbar — hat sich die txAdmin-Version geändert?")
    }
}
