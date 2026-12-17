package de.topicelite.admin_panel.inventory

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.services.fivem.ConsumeDefaults
import de.topicelite.admin_panel.services.fivem.LuaData

/**
 * The extension "Consumption through ox_inventory" (`OxConsumeExtension`): the consume fields of an item as the fields
 * ox_inventory itself knows (`client.status`, `client.anim`, `client.prop`, `client.usetime`, `consume`). ox gives
 * the status to the framework (ESX: `esx_status`, Qbox: its own needs), no further script is needed.
 *
 * Status and animation come from [ConsumeDefaults] (same values as esx_basicneeds); the prop positions are those
 * of the burger and water items that ship with ox_inventory (`data/items.lua`, `data/animations.lua`).
 * JSON form, the same for the database route and the file route ([LuaData.renderFields]).
 */
object OxConsume {
    private val nodes = JsonNodeFactory.instance
    const val USE_TIME_MS = 2500

    fun fields(item: ItemDefinition): ObjectNode {
        val drink = item.consumeType == ConsumeType.DRINK
        val preset = ConsumeDefaults.of(item.consumeType)
        val out = nodes.objectNode()
        val client = out.putObject("client")
        client.putObject("status").put(if (drink) "thirst" else "hunger", item.consumeStatus ?: preset.status)
        client.putObject("anim")
            .put("dict", if (drink) "mp_player_intdrink" else "mp_player_inteat@burger")
            .put("clip", if (drink) "loop_bottle" else "mp_player_int_eat_burger_fp")
        val prop = client.putObject("prop").put("model", item.consumeProp?.takeIf { it.isNotBlank() } ?: preset.prop)
        prop.set<ObjectNode>("pos", vec(if (drink) listOf(0.03, 0.03, 0.02) else listOf(0.02, 0.02, -0.02)))
        prop.set<ObjectNode>("rot", vec(if (drink) listOf(0.0, 0.0, -1.5) else listOf(0.0, 0.0, 0.0)))
        client.put("usetime", USE_TIME_MS)
        if (!item.consumeRemove) out.put("consume", 0)
        return out
    }

    private fun vec(values: List<Double>): ObjectNode =
        nodes.objectNode().also { node -> node.putArray(LuaData.VEC).also { arr -> values.forEach { arr.add(it) } } }
}
