package de.topicelite.admin_panel.services.grafana

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode

/**
 * Copy of a main-org dashboard for a Grafana group: Loki points to the filtered datasource; anything with another
 * datasource and library panels are dropped, because a second, unfiltered source must never appear there.
 */
object GrafanaDashboardCopier {

    data class Result(val dashboard: ObjectNode, val droppedPanels: Int, val droppedVariables: Int)

    private enum class Kind { LOKI, NEUTRAL, NONE, OTHER }

    fun copy(source: JsonNode, targetDatasourceUid: String, sourceDatasources: List<GrafanaDatasource>): Result {
        val dash = source.deepCopy<JsonNode>() as ObjectNode
        dash.remove("id")
        dash.remove("version")
        val kinds = DatasourceKinds(sourceDatasources)
        val droppedPanels = dropPanels(dash.get("panels"), kinds)
        val droppedVariables = dropVariables(dash, kinds)
        dropAnnotations(dash, kinds)
        pointLokiAt(dash, targetDatasourceUid, kinds)
        return Result(dash, droppedPanels, droppedVariables)
    }

    /** Recurses into rows (`panels` inside a panel). */
    private fun dropPanels(panels: JsonNode?, kinds: DatasourceKinds): Int {
        if (panels !is ArrayNode) return 0
        val dropped = removeWhere(panels) { !panelOk(it, kinds) }
        return dropped + panels.sumOf { dropPanels(it.get("panels"), kinds) }
    }

    private fun panelOk(panel: JsonNode, kinds: DatasourceKinds): Boolean {
        if (panel.has("libraryPanel")) return false
        if (kinds.of(panel.get("datasource")) == Kind.OTHER) return false
        return panel.path("targets").none { kinds.of(it.get("datasource")) == Kind.OTHER }
    }

    private fun dropVariables(dash: ObjectNode, kinds: DatasourceKinds): Int {
        val list = dash.path("templating").get("list") as? ArrayNode ?: return 0
        return removeWhere(list) { v ->
            when (v.path("type").asText()) {
                "datasource" -> v.path("query").asText() != "loki"
                "query", "adhoc" -> kinds.of(v.get("datasource")).let { k -> k != Kind.LOKI && k != Kind.NONE }
                else -> false
            }
        }
    }

    /** The built-in annotation (`builtIn = 1`) uses Grafana itself and always stays. */
    private fun dropAnnotations(dash: ObjectNode, kinds: DatasourceKinds) {
        val list = dash.path("annotations").get("list") as? ArrayNode ?: return
        removeWhere(list) { a -> a.path("builtIn").asInt(0) != 1 && kinds.of(a.get("datasource")) == Kind.OTHER }
    }

    private fun pointLokiAt(node: JsonNode, targetDatasourceUid: String, kinds: DatasourceKinds) {
        when (node) {
            is ObjectNode -> {
                val ds = node.get("datasource")
                if (ds != null && kinds.of(ds) == Kind.LOKI) {
                    node.set<JsonNode>("datasource", JsonNodeFactory.instance.objectNode()
                        .put("type", "loki").put("uid", targetDatasourceUid))
                }
                node.properties().forEach { (name, child) -> if (name != "datasource") pointLokiAt(child, targetDatasourceUid, kinds) }
            }
            is ArrayNode -> node.forEach { pointLokiAt(it, targetDatasourceUid, kinds) }
            else -> {}
        }
    }

    /** Removes by index (backwards), not through the iterator: that one need not support `remove()`. */
    private fun removeWhere(array: ArrayNode, drop: (JsonNode) -> Boolean): Int {
        val doomed = (0 until array.size()).filter { drop(array.get(it)) }
        doomed.asReversed().forEach { array.remove(it) }
        return doomed.size
    }

    /**
     * Kind of a datasource reference (uid or name, string or object). References like `-- Grafana --` are built in;
     * without a known type a name containing "loki" counts as Loki.
     */
    private class DatasourceKinds(sourceDatasources: List<GrafanaDatasource>) {
        private val types = sourceDatasources.associate { it.uid to it.type } + sourceDatasources.associate { it.name to it.type }

        fun of(ds: JsonNode?): Kind {
            if (ds == null || ds.isNull || ds.isMissingNode) return Kind.NONE
            val ref = when {
                ds.isTextual -> ds.asText()
                ds.isObject -> ds.path("uid").asText("")
                else -> return Kind.OTHER
            }
            if (ref.startsWith("-- ")) return Kind.NEUTRAL
            return when (typeOf(ds, ref)) {
                "none" -> Kind.NONE
                "loki" -> Kind.LOKI
                "grafana", "datasource", "__expr__" -> Kind.NEUTRAL
                else -> Kind.OTHER
            }
        }

        private fun typeOf(ds: JsonNode, ref: String): String =
            (if (ds.isObject) ds.path("type").asText("") else "").ifBlank { types[ref] ?: "" }
                .ifBlank { if (ref.isBlank()) "none" else if (ref.contains("loki", ignoreCase = true)) "loki" else "" }
    }
}
