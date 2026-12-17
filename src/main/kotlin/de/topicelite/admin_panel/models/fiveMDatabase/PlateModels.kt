package de.topicelite.admin_panel.models.fiveMDatabase

/**
 * An occurrence of the plate in the game DB.
 *
 * `embedded = false`: the column value **is** the plate (`owned_vehicles.plate`,
 * `impound_records.plate`, …) and is set.
 * `embedded = true`: the plate sits **inside** a larger text (props JSON `owned_vehicles.vehicle`,
 * `vehicle_parking.tuning`, item metadata) and is replaced via `REPLACE`.
 */
data class PlateOccurrence(
    val table: String,
    val column: String,
    val rows: Int,
    val embedded: Boolean,
) {
    val label: String get() = "$table.$column"
}

/**
 * Result of the database-wide plate scan.
 *
 * @param reachable `false` = the game DB was unreachable. Deliberately separate from "no occurrences":
 *   a DB outage must not look like "nothing depends on it".
 */
data class PlateScanResult(
    val plate: String,
    val occurrences: List<PlateOccurrence>,
    val scannedColumns: Int,
    val reachable: Boolean,
) {
    val totalRows: Int get() = occurrences.sumOf { it.rows }
    val exactOccurrences: List<PlateOccurrence> get() = occurrences.filter { !it.embedded }
    val embeddedOccurrences: List<PlateOccurrence> get() = occurrences.filter { it.embedded }
}

/** Answer of the live check in the input field (`GET …/plate/check`). */
data class PlateCheckResult(
    val ok: Boolean,
    /** Trimmed input: exactly the value that would be stored. */
    val normalized: String,
    /** Translated by the controller before the answer goes to the page as JSON. */
    val message: de.topicelite.admin_panel.i18n.UiMessage,
)

/**
 * What happens to an occurrence when a vehicle is deleted (`FiveMVehicleDeleteService`).
 *
 * - `FORCED`: always removed: `owned_vehicles` (with props JSON, trunk, glovebox) and
 *   `vehicle_parking.tuning`. Without them it would not be a deletion.
 * - `OPTIONAL`: a plate column of its own in another table; the row is deleted unless the admin
 *   deselects it in the modal. Deselectable because a plate there may belong to a **different**
 *   vehicle (`lunar_jobscreator_vehicles`, `hex_camper`, …).
 * - `UNTOUCHED`: the plate is only embedded in a larger value (vehicle keys in `ox_inventory.data`);
 *   the row is a whole stash and stays.
 */
enum class VehicleDeleteMode { FORCED, OPTIONAL, UNTOUCHED }

data class VehicleDeleteTarget(val occurrence: PlateOccurrence, val mode: VehicleDeleteMode)

/** Result of a vehicle deletion; the controller translates `message` for the flash attribute. */
data class VehicleDeleteResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val plate: String? = null,
    val deletedRows: Int = 0,
    val tables: Set<String> = emptySet(),
    val backupFileName: String? = null,
)

/** Result of a plate change; the controller translates `message` for the flash attribute. */
data class PlateChangeResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val oldPlate: String? = null,
    val newPlate: String? = null,
    val affectedRows: Int = 0,
    val tables: Set<String> = emptySet(),
    val backupFileName: String? = null,
)
