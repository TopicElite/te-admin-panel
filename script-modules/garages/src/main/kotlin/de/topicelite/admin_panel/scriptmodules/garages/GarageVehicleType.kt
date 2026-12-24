package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Vehicle type of a garage (`type` in `te_garage/config/garages.lua`).
 *
 * ⚠️ The type decides which vehicles can be in the garage at all (`Garage.TypeCondition`): a boat in a
 * `car` garage could never be taken out again. That is why moving fleet vehicles requires source and
 * target garage to have the same type.
 *
 * `car` also covers the ESX default `vehicle` (see `Garage.TypeCondition`); without that, no purchased
 * vehicle would be in any garage.
 */
enum class GarageVehicleType(val luaValue: String) : Translatable {
    CAR("car"),
    BOAT("boat"),
    AIR("air"),
    ;

    override val labelKey: String get() = "garages.vehicle-type.$luaValue"

    companion object {
        fun fromLua(value: String?): GarageVehicleType =
            entries.firstOrNull { it.luaValue.equals(value?.trim(), ignoreCase = true) } ?: CAR
    }
}
