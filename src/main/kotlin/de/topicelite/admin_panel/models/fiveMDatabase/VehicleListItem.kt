package de.topicelite.admin_panel.models.fiveMDatabase

/**
 * A row of the vehicle overview (`/fivem/vehicles`).
 *
 * The status comes from **`owned_vehicles.stored`** (0 = out, 1 = stored, 2 = impounded), not from the
 * jg columns `in_garage`/`impound`.
 */
data class VehicleListItem(
    val plate: String,
    val spawnname: String?,
    val ownerIdentifier: String?,
    val ownerName: String?,
    /** `garage_id` from the DB: the **key** of a garage, not the display name. */
    val garageKey: String?,
    /** Resolved display name; `null` if the key matches no panel garage. */
    val garageLabel: String?,
    /** `car` / `boat` / `air`, ESX default `vehicle`. */
    val vehicleType: String,
    val stored: Boolean,
    val isImpounded: Boolean,
    /** Stored model hash without a known name (ESX without a vehicle list); the page shows „Hash …“. */
    val modelHash: Long? = null,
) {
    /** Faction fleet vehicle (`owner = 'job:<name>'`), otherwise a private vehicle. */
    val fleetJob: String?
        get() = ownerIdentifier?.takeIf { it.startsWith("job:") }?.removePrefix("job:")?.takeIf { it.isNotBlank() }

    /** Whether `garage_id` points to a garage the panel does not know (any more). */
    val garageUnknown: Boolean
        get() = !garageKey.isNullOrBlank() && garageLabel == null

    val statusLabel: String
        get() = if (isImpounded) "Beschlagnahmt" else if (stored) "Eingeparkt" else "Ausgeparkt"

    /** Message key of the status for the page (`fivem.vehicle.status.*`); [statusLabel] stays German for notes. */
    val statusKey: String
        get() = "fivem.vehicle.status." + statusCode

    /** `impounded`, `stored` or `out`. */
    val statusCode: String
        get() = if (isImpounded) "impounded" else if (stored) "stored" else "out"
}
