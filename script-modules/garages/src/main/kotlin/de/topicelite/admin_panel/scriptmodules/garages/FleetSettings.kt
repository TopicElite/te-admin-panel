package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.SettingRules
import de.topicelite.admin_panel.settings.SettingType

/**
 * Limits of the faction fleet (tab "Operations"): mirror `Config.FleetMaxPerAdd`, `Config.FleetPlatePrefixMaxLen` and
 * `Config.FleetPlateDigits` of `te_garage`, because the panel writes the vehicle table directly ([GarageConfig]).
 */
object FleetSettings {
    val FLEET_MAX_PER_ADD = SettingKey(
        key = "fleet.max-per-add",
        type = SettingType.Number,
        default = 20,
        category = SettingCategory.OPERATIONS,
        module = GaragesModule.FLEET,
        validate = SettingRules.within(1..200),
    )
    val FLEET_PLATE_PREFIX_MAX_LENGTH = SettingKey(
        key = "fleet.plate-prefix-max-length",
        type = SettingType.Number,
        default = 5,
        category = SettingCategory.OPERATIONS,
        module = GaragesModule.FLEET,
        validate = SettingRules.within(1..7),
    )
    val FLEET_PLATE_DIGITS = SettingKey(
        key = "fleet.plate-digits",
        type = SettingType.Number,
        default = 3,
        category = SettingCategory.OPERATIONS,
        module = GaragesModule.FLEET,
        validate = SettingRules.within(1..7),
    )

    val all: List<SettingKey<*>> = listOf(FLEET_MAX_PER_ADD, FLEET_PLATE_PREFIX_MAX_LENGTH, FLEET_PLATE_DIGITS)
}
