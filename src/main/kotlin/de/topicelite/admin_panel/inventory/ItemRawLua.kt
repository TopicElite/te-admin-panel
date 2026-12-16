package de.topicelite.admin_panel.inventory

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import de.topicelite.admin_panel.services.fivem.LuaData
import de.topicelite.admin_panel.services.fivem.LuaField
import de.topicelite.admin_panel.services.fivem.LuaSyntax

/**
 * The raw Lua of an item split at its top-level fields: fields that are plain data ([LuaData]) and fields that
 * contain code (functions, calls, expressions). Data travels as data on both routes; code only where the server
 * allows raw Lua with code ([de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings.codeAllowed]), as source text in a guarded block (docs/items.md).
 */
data class ItemRawLua(
    /** The data fields in their original text, in order (for the file route, which keeps the formatting). */
    val dataSources: List<String>,
    /** The data fields as JSON (for the database route). */
    val data: ObjectNode,
    /** The fields with code in their original text, in order. */
    val code: List<LuaField>,
) {
    val hasCode: Boolean get() = code.isNotEmpty()

    /** The code fields as one block of fields (`a = …,\nb = …,`), `null` without code. */
    val codeSource: String? get() = code.takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.source}," }

    /** Names of the code fields for messages (`[3]` for a positional field). */
    val codeKeys: List<String> get() = code.mapIndexed { i, f -> f.key ?: "[${i + 1}]" }

    companion object {
        private val nodes = JsonNodeFactory.instance
        val EMPTY = ItemRawLua(emptyList(), nodes.objectNode(), emptyList())

        /** Splits [text]; throws [de.topicelite.admin_panel.services.fivem.LuaSyntaxException] for invalid Lua. */
        fun split(text: String?): ItemRawLua {
            if (text.isNullOrBlank()) return EMPTY
            val dataSources = mutableListOf<String>()
            val data = nodes.objectNode()
            val code = mutableListOf<LuaField>()
            var position = 0
            LuaSyntax.fields(text).forEach { field ->
                if (field.key == null) position++
                if (LuaData.problem(field.source) != null) {
                    code += field
                    return@forEach
                }
                dataSources += field.source
                val parsed = LuaData.parseFields(field.source)
                // A positional data field parses as key "1"; keep its place among the positional fields.
                parsed.properties().forEach { (key, value) ->
                    data.set<JsonNode>(if (field.key == null) position.toString() else key, value)
                }
            }
            return ItemRawLua(dataSources, data, code)
        }
    }
}
