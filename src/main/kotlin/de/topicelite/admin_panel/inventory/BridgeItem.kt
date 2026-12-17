package de.topicelite.admin_panel.inventory

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.services.fivem.LuaData
import de.topicelite.admin_panel.services.fivem.LuaSyntaxException

/**
 * One item as it lies in `te_items` of a game database (`te_bridge/sql/items.sql`). [data] holds every
 * further field of the inventory (ox_inventory: `consume`, `client`, `server` …) in the JSON form of [LuaData].
 * [code] holds raw Lua fields with code as source text, only where the server allows it ([ItemOutputOptions]);
 * te_bridge writes each such item in its own guarded block.
 */
data class BridgeItem(
    val name: String,
    val label: String,
    val weight: Int,
    val stackable: Boolean,
    val closeOnUse: Boolean,
    val description: String?,
    val degrade: Int?,
    val image: String?,
    val data: ObjectNode,
    val code: String? = null,
) {
    /** Same content, compared by value (the JSON text of [data] is stable, keys sorted). */
    fun sameAs(other: BridgeItem): Boolean = copy(data = EMPTY) == other.copy(data = EMPTY) && dataJson() == other.dataJson()

    fun dataJson(): String? = data.takeIf { !it.isEmpty }?.let(BridgeItemJson::write)

    companion object {
        const val MAX_NAME = 64
        const val MAX_LABEL = 100
        private val EMPTY: ObjectNode = JsonNodeFactory.instance.objectNode()
    }
}

/** An item the database route cannot carry (or only in part), with the reason shown in the history. */
data class SkippedItem(val name: String, val reason: String)

/**
 * What an item may carry on one server: [consumeViaOx] = the extension "Consumption through ox_inventory" is on (the consume
 * fields become `client.status` & Co.), [allowCode] = raw Lua with code is allowed (docs/items.md).
 */
data class ItemOutputOptions(val consumeViaOx: Boolean, val allowCode: Boolean) {
    companion object {
        val NONE = ItemOutputOptions(consumeViaOx = false, allowCode = false)
    }
}

/**
 * [ItemDefinition] → [BridgeItem], the same fields the generator writes into `items.lua`
 * (`LuaGeneratorService.generateOxItems`). Raw Lua is split at its fields ([ItemRawLua]): data fields always go,
 * fields with code only with [ItemOutputOptions.allowCode] — without it the item goes with its data part and a
 * note names the fields that stay by hand in `data/items.lua`.
 */
object BridgeItemMapper {
    private val nodes = JsonNodeFactory.instance
    private val CORE = setOf("label", "weight", "stack", "close", "description", "degrade")

    /** The rows, and the notes for the history (skipped items and items that went without their code). */
    fun map(items: List<ItemDefinition>, options: ItemOutputOptions = ItemOutputOptions.NONE): Pair<List<BridgeItem>, List<SkippedItem>> {
        val mapped = mutableListOf<BridgeItem>()
        val notes = mutableListOf<SkippedItem>()
        items.filter { it.name.isNotBlank() }.sortedBy { it.name }.forEach { item ->
            when (val result = map(item, options)) {
                is Mapped.Ok -> {
                    mapped += result.item
                    result.note?.let { notes += SkippedItem(item.name, it) }
                }
                is Mapped.Skipped -> notes += result.skipped
            }
        }
        return mapped to notes
    }

    sealed interface Mapped {
        data class Ok(val item: BridgeItem, val note: String? = null) : Mapped
        data class Skipped(val skipped: SkippedItem) : Mapped
    }

    fun map(item: ItemDefinition, options: ItemOutputOptions = ItemOutputOptions.NONE): Mapped {
        if (item.name.length > BridgeItem.MAX_NAME) return skip(item, "Name länger als ${BridgeItem.MAX_NAME} Zeichen")
        val raw = try {
            ItemRawLua.split(item.rawLua)
        } catch (e: LuaSyntaxException) {
            return skip(item, "Raw-Lua ist kein gültiges Lua (${e.message})")
        }
        // Like in the generated file: the raw fields come after the columns and win; rawOnly has no columns.
        val fields = nodes.objectNode()
        if (!item.rawOnly) {
            fields.put("label", item.label).put("weight", item.weight).put("stack", item.stackable).put("close", item.closeOnUse)
            item.description?.takeIf { it.isNotBlank() }?.let { fields.put("description", it) }
            item.degradeMinutes?.let { fields.put("degrade", it) }
            item.image?.takeIf { it.isNotBlank() && it != "${item.name}.png" }?.let {
                fields.putObject("client").put("image", it)
            }
            if (options.consumeViaOx && item.consumable) merge(fields, OxConsume.fields(item))
        }
        merge(fields, raw.data)
        val row = fromFields(item.name, fields, fallbackLabel = item.label)
        if (!raw.hasCode) return Mapped.Ok(row)
        if (options.allowCode) return Mapped.Ok(row.copy(code = raw.codeSource))
        return Mapped.Ok(
            row,
            "nur Datenteil — Felder mit Code (${raw.codeKeys.joinToString()}) gehen nur mit „Raw-Lua mit Code erlauben“ " +
                "und bleiben sonst in data/items.lua von Hand",
        )
    }

    /** Splits a full item table into the columns and [BridgeItem.data]; used for the panel and for imports. */
    fun fromFields(name: String, fields: ObjectNode, fallbackLabel: String = name): BridgeItem {
        val data = fields.deepCopy()
        CORE.forEach { data.remove(it) }
        val client = data.get("client") as? ObjectNode
        val image = client?.get("image")?.takeIf { it.isTextual }?.asText()
        if (client != null && image != null) {
            client.remove("image")
            if (client.isEmpty) data.remove("client")
        }
        return BridgeItem(
            name = name,
            label = fields.text("label")?.take(BridgeItem.MAX_LABEL) ?: fallbackLabel.take(BridgeItem.MAX_LABEL),
            weight = fields.get("weight")?.takeIf { it.isNumber }?.asInt() ?: 0,
            stackable = fields.get("stack")?.takeIf { it.isBoolean }?.asBoolean() ?: true,
            closeOnUse = fields.get("close")?.takeIf { it.isBoolean }?.asBoolean() ?: true,
            description = fields.text("description"),
            degrade = fields.get("degrade")?.takeIf { it.isNumber }?.asInt(),
            image = image,
            data = data,
        )
    }

    /** Deep merge: tables are merged key by key, anything else from [over] replaces. */
    fun merge(into: ObjectNode, over: ObjectNode) {
        over.properties().forEach { (key, value) ->
            val current = into.get(key)
            if (current is ObjectNode && value is ObjectNode && !LuaData.isVector(value)) merge(current, value)
            else into.set<JsonNode>(key, value)
        }
    }

    private fun ObjectNode.text(key: String): String? = get(key)?.takeIf { it.isTextual }?.asText()?.takeIf { it.isNotBlank() }

    private fun skip(item: ItemDefinition, reason: String) = Mapped.Skipped(SkippedItem(item.name, reason))
}
