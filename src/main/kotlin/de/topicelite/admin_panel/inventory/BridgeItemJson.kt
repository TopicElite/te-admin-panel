package de.topicelite.admin_panel.inventory

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue

/**
 * JSON of `te_items.data` and of the publication snapshots. Keys are written sorted, so the same content is
 * always the same text — publications compare items by it.
 */
object BridgeItemJson {
    private val mapper = jacksonObjectMapper()
    private val nodes = JsonNodeFactory.instance

    fun write(node: JsonNode): String = mapper.writeValueAsString(sorted(node))

    /** An object, or an empty one for blank text or anything that is not an object. */
    fun readObject(text: String?): ObjectNode {
        if (text.isNullOrBlank()) return nodes.objectNode()
        return runCatching { mapper.readTree(text) }.getOrNull() as? ObjectNode ?: nodes.objectNode()
    }

    fun writeSnapshot(items: List<BridgeItem>): String =
        mapper.writeValueAsString(items.sortedBy { it.name }.map { it.copy(data = sorted(it.data) as ObjectNode) })

    fun readSnapshot(text: String): List<BridgeItem> = mapper.readValue(text)

    private fun sorted(node: JsonNode): JsonNode = when (node) {
        is ObjectNode -> nodes.objectNode().also { out ->
            node.fieldNames().asSequence().sorted().forEach { out.set<JsonNode>(it, sorted(node.get(it))) }
        }
        is ArrayNode -> nodes.arrayNode().also { out -> node.forEach { out.add(sorted(it)) } }
        else -> node
    }
}
