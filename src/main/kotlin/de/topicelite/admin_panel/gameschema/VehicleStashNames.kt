package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.UiMessage

/** The two inventories of a vehicle. */
enum class VehiclePart { TRUNK, GLOVEBOX }

/**
 * Names of the stash rows that hold the trunk and the glovebox of a vehicle, where the inventory keeps them as
 * stashes instead of columns of the vehicle row (qb-inventory: rows `trunk-<plate>` and `glovebox-<plate>` of the
 * table `inventories`). Each name is a template with `{plate}`; `null` = the inventory has no such stash.
 *
 * YAML (top level of a profile or override): `vehicleStashes: { trunk: "trunk-{plate}", glovebox: "glovebox-{plate}" }`.
 * Used only where the mapping has no `vehicle.trunk`/`vehicle.glovebox` column.
 */
data class VehicleStashNames(val trunk: String? = null, val glovebox: String? = null) {
    fun template(part: VehiclePart): String? = when (part) {
        VehiclePart.TRUNK -> trunk
        VehiclePart.GLOVEBOX -> glovebox
    }

    /** The stash name of [part] for [plate]; `null` without a template. */
    fun nameOf(part: VehiclePart, plate: String): String? = template(part)?.replace(PLATE, plate.trim())

    /** Every stash name of [plate], with its part. */
    fun namesOf(plate: String): Map<VehiclePart, String> =
        VehiclePart.entries.mapNotNull { part -> nameOf(part, plate)?.let { part to it } }.toMap()

    companion object {
        const val PLATE = "{plate}"
        private const val MAX_LENGTH = 60

        /** Why [template] is no usable name template; `null` when it is. */
        fun problem(template: String): UiMessage? =
            if (template.isBlank() || template.length > MAX_LENGTH || template.split(PLATE).size != 2) {
                UiMessage("game-schema.yaml.vehicle-stash", template.take(80))
            } else {
                null
            }
    }
}
