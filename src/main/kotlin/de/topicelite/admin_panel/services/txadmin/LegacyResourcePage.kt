package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.databind.ObjectMapper
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.txadmin.TxAdminService.ResourceInfo
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Resource-Liste aus txAdmins Legacy-Seite `/legacy/resources`. txAdmin 8.1.1 hat dafür **keine**
 * JSON-Route; das Ergebnis von `txaReportResources` steckt als Base64-JSON in der Seite
 * (`JSON.parse(atob(`…`))`). Ändert sich die Seite mit einem txAdmin-Update, schlägt das hier mit einer
 * klaren Meldung fehl, statt still eine leere Liste zu zeigen.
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
