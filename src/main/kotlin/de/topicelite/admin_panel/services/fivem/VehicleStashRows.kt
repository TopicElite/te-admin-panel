package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.GameSchema
import de.topicelite.admin_panel.gameschema.StashEntity
import de.topicelite.admin_panel.gameschema.VehiclePart

/**
 * The stash rows of a vehicle that are named after its plate (qb-inventory: `trunk-<plate>`, `glovebox-<plate>` in
 * `inventories`, `vehicleStashes` of the mapping). The plate scan does not find them (the name column holds no
 * plain plate), so plate change and vehicle delete take them along through here. Names only from the mapping.
 */
internal object VehicleStashRows {
    /** One rename of a stash row: `UPDATE <sql> ` with [params] (new name, old name). */
    data class Rename(val sql: String, val params: List<Any>)

    /** The rows of [plate] as scopes for backup and delete; empty where the vehicle row holds trunk and glovebox. */
    fun scopes(schema: GameSchema, plate: String): List<SqlScope> {
        val target = target(schema) ?: return emptyList()
        return names(schema, plate).values.map { SqlScope(target.first, "${target.second} = ?", listOf(it)) }
    }

    /** Renames from [oldPlate] to [newPlate], one statement per part. */
    fun renames(schema: GameSchema, oldPlate: String, newPlate: String): List<Rename> {
        val (table, column) = target(schema) ?: return emptyList()
        val old = names(schema, oldPlate)
        val new = names(schema, newPlate)
        return old.mapNotNull { (part, oldName) ->
            new[part]?.let { Rename("UPDATE `$table` SET $column = ? WHERE $column = ?", listOf(it, oldName)) }
        }
    }

    private fun names(schema: GameSchema, plate: String): Map<VehiclePart, String> =
        VehiclePart.entries.mapNotNull { part -> schema.vehicleStashName(part, plate)?.let { part to it } }.toMap()

    /** Table name (plain) and quoted name column of the stash table; `null` without a plain name column. */
    private fun target(schema: GameSchema): Pair<String, String>? {
        val table = schema.table(StashEntity) ?: return null
        val name = schema.resolve(StashEntity.name)?.takeIf { it.json == null } ?: return null
        return table.name to name.column.quoted
    }
}
