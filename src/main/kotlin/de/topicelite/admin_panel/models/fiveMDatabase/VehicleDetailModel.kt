package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

/**
 * Vehicle detail page (`/fivem/vehicle/{plate}/view`).
 *
 * **`owned_vehicles.stored`** is the source of truth (0/1/2); the jg columns `in_garage`/`impound` drift
 * and are not read. Impound details come from the table `impound_records`, not `owned_vehicles.reason`.
 */
data class VehicleDetailModel(
    val plate: String,
    val spawnname: String?,
    val ownerIdentifier: String?,
    val ownerName: String?,
    val ownerLicenseHash: String?,
    /** `garage_id` from the DB: the **key**, not the display name. */
    val garageKey: String?,
    /** Resolved display name; `null` if the key matches no panel garage. */
    val garageLabel: String?,
    /** `car` / `boat` / `air`, ESX default `vehicle`. */
    val vehicleType: String,
    val stored: Boolean,
    val isImpounded: Boolean,
    val impoundReason: String?,
    /** Released at; `null` for a permanent impound. */
    val impoundReleaseAt: LocalDateTime?,
    val impoundPermanent: Boolean,
    /** Fee set by the officer; `null` = default rate from `Config.ImpoundFee`. */
    val impoundFee: Int?,
    val bodyHealth: Double?,
    val engineHealth: Double?,
    val fuelLevel: Double?,
    val gloveboxItems: List<InventoryItem>,
    val trunkItems: List<InventoryItem>,
    /** Stored model hash without a known name (ESX without a vehicle list); the page shows „Hash …“. */
    val modelHash: Long? = null,
) {
    /** Faction fleet vehicle (`owner = 'job:<name>'`), otherwise a private vehicle. */
    val fleetJob: String?
        get() = ownerIdentifier?.takeIf { it.startsWith("job:") }?.removePrefix("job:")?.takeIf { it.isNotBlank() }

    /** The owner's file; `null` for fleet vehicles and when the owner is not a character. */
    val ownerPath: String?
        get() = if (fleetJob != null || ownerName == null) null else CharacterLinks.view(ownerIdentifier)

    val garageUnknown: Boolean
        get() = !garageKey.isNullOrBlank() && garageLabel == null

    val statusLabel: String
        get() = if (isImpounded) "Beschlagnahmt" else if (stored) "Eingeparkt" else "Ausgeparkt"

    /** Message key of the status for the page (`fivem.vehicle.status.*`); [statusLabel] stays German for notes. */
    val statusKey: String
        get() = "fivem.vehicle.status." + statusCode

    /** The same in lower case for the middle of a sentence (`fivem.vehicle.state.*`). */
    val stateKey: String
        get() = "fivem.vehicle.state." + statusCode

    /** `impounded`, `stored` or `out`. */
    val statusCode: String
        get() = if (isImpounded) "impounded" else if (stored) "stored" else "out"

    /** Only stored vehicles can be moved (see `Garage.GarageAcceptsVehicle`). */
    val transferable: Boolean get() = stored && !isImpounded
}
