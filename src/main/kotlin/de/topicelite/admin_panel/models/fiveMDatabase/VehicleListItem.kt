package de.topicelite.admin_panel.models.fiveMDatabase

/**
 * Eine Zeile der Fahrzeug-Uebersicht (`/fivem/vehicles`).
 *
 * Status kommt seit dem Umbau auf te_garage aus **`owned_vehicles.stored`** (0 = ausgeparkt,
 * 1 = eingeparkt, 2 = beschlagnahmt) — nicht mehr aus den jg-Spalten `in_garage`/`impound`.
 */
data class VehicleListItem(
    val plate: String,
    val spawnname: String?,
    val ownerIdentifier: String?,
    val ownerName: String?,
    /** `garage_id` aus der DB — der **Key** einer Garage, nicht der Anzeigename. */
    val garageKey: String?,
    /** Aufgeloester Anzeigename; `null`, wenn der Key zu keiner Panel-Garage passt. */
    val garageLabel: String?,
    /** `car` / `boat` / `air`, ESX-Default `vehicle`. */
    val vehicleType: String,
    val stored: Boolean,
    val isImpounded: Boolean,
    /** Stored model hash without a known name (ESX without a vehicle list); the page shows „Hash …“. */
    val modelHash: Long? = null,
) {
    /** Flottenfahrzeug der Fraktion (`owner = 'job:<name>'`), sonst Privatfahrzeug. */
    val fleetJob: String?
        get() = ownerIdentifier?.takeIf { it.startsWith("job:") }?.removePrefix("job:")?.takeIf { it.isNotBlank() }

    /** Zeigt `garage_id` auf eine Garage, die es im Panel nicht (mehr) gibt? */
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
