package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * Configuration of the panel-managed garages (`te_garage`) and the faction fleet.
 *
 * ⚠️ **The path has to point to where `te_garage` really lies on the server.** `regenerateDev()` simply writes the file
 * to the given place — if the resource lies elsewhere, **the write still succeeds** and the panel reports success, only
 * nobody loads the file. No error shows up anywhere; it only shows when nothing changes in the game. The default fits
 * a resource folder `[scripts]`; a different folder is set with `CONFIG_GARAGE_GARAGES_RELATIVE_PATH`.
 *
 * The path applies to **both** ways: `regenerateDev()` (panel → test server) and the deploy request that later
 * transfers the file to the live server. So it has to be right on both servers.
 *
 * The fleet limits mirror `Config.FleetMaxPerAdd` / `Config.FleetPlatePrefixMaxLen` / `Config.FleetPlateDigits` of
 * `te_garage/config/config.default.lua` (changed by the operator in `config/config.lua`). They exist a second time
 * as settings (tab "Operations"), because the panel writes the vehicle table directly and never sees the Lua
 * config — whoever changes them there has to change them here too.
 */
@Component
class GarageConfig(private val settings: SettingsService) {

    @Value("\${config.garage.garages-relative-path:[scripts]/te_garage/config/garages.lua}")
    var garagesRelativePath: String = "[scripts]/te_garage/config/garages.lua"

    /** Maximum vehicles created per operation (`Config.FleetMaxPerAdd`). */
    val fleetMaxPerAdd: Int get() = settings.get(FleetSettings.FLEET_MAX_PER_ADD)

    /** Maximum length of a plate prefix (`Config.FleetPlatePrefixMaxLen`). */
    val fleetPlatePrefixMaxLen: Int get() = settings.get(FleetSettings.FLEET_PLATE_PREFIX_MAX_LENGTH)

    /** Digits of the running number after the prefix (`Config.FleetPlateDigits`). */
    val fleetPlateDigits: Int get() = settings.get(FleetSettings.FLEET_PLATE_DIGITS)
}
