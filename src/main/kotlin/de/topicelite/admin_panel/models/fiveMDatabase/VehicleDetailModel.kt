package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

/**
 * Fahrzeug-Detailseite (`/fivem/vehicle/{plate}/view`).
 *
 * Seit dem Umbau auf te_garage ist **`owned_vehicles.stored`** die Wahrheit (0/1/2); die jg-Spalten
 * `in_garage`/`impound` werden nicht mehr gelesen. Die Impound-Angaben stammen aus der Tabelle
 * `impound_records`, nicht mehr aus `owned_vehicles.reason`.
 *
 * Das frühere Feld `isInAdvancedParking` ist entfallen: te_garage kennt nur die drei
 * `stored`-Zustaende, ein „steht per Advanced Parking am Strassenrand" gibt es darin nicht.
 */
data class VehicleDetailModel(
    val plate: String,
    val spawnname: String?,
    val ownerIdentifier: String?,
    val ownerName: String?,
    val ownerLicenseHash: String?,
    /** `garage_id` aus der DB — der **Key**, nicht der Anzeigename. */
    val garageKey: String?,
    /** Aufgeloester Anzeigename; `null`, wenn der Key zu keiner Panel-Garage passt. */
    val garageLabel: String?,
    /** `car` / `boat` / `air`, ESX-Default `vehicle`. */
    val vehicleType: String,
    val stored: Boolean,
    val isImpounded: Boolean,
    val impoundReason: String?,
    /** Frei ab; `null` bei dauerhafter Beschlagnahmung. */
    val impoundReleaseAt: LocalDateTime?,
    val impoundPermanent: Boolean,
    /** Vom Beamten gesetzte Gebuehr; `null` = Standardsatz aus `Config.ImpoundFee`. */
    val impoundFee: Int?,
    val bodyHealth: Double?,
    val engineHealth: Double?,
    val fuelLevel: Double?,
    val gloveboxItems: List<InventoryItem>,
    val trunkItems: List<InventoryItem>,
    /** Stored model hash without a known name (ESX without a vehicle list); the page shows „Hash …“. */
    val modelHash: Long? = null,
) {
    /** Flottenfahrzeug der Fraktion (`owner = 'job:<name>'`), sonst Privatfahrzeug. */
    val fleetJob: String?
        get() = ownerIdentifier?.takeIf { it.startsWith("job:") }?.removePrefix("job:")?.takeIf { it.isNotBlank() }

    /** Akte des Besitzers; `null` bei Flottenfahrzeugen und wenn der Besitzer kein Charakter ist. */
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

    /** Verlegen geht nur bei eingeparkten Fahrzeugen (siehe `Garage.GarageAcceptsVehicle`). */
    val transferable: Boolean get() = stored && !isImpounded
}
