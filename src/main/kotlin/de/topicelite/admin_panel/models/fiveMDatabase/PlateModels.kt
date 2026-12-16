package de.topicelite.admin_panel.models.fiveMDatabase

/**
 * Eine Fundstelle des Kennzeichens in der Game-DB.
 *
 * `embedded = false` heißt: der Spaltenwert **ist** das Kennzeichen (`owned_vehicles.plate`,
 * `impound_records.plate`, …) und wird gesetzt.
 * `embedded = true` heißt: das Kennzeichen steckt **in** einem größeren Text — Props-JSON
 * (`owned_vehicles.vehicle`), `vehicle_parking.tuning`, Item-Metadaten — und wird per `REPLACE`
 * ersetzt.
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
 * Ergebnis des DB-weiten Kennzeichen-Scans.
 *
 * @param reachable `false` = die Game-DB war nicht erreichbar. Bewusst getrennt von „keine
 *   Fundstellen": ein DB-Ausfall darf nicht wie „hängt nichts dran" aussehen.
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

/** Antwort der Live-Prüfung im Eingabefeld (`GET …/plate/check`). */
data class PlateCheckResult(
    val ok: Boolean,
    /** Getrimmte Fassung der Eingabe — genau der Wert, der gespeichert würde. */
    val normalized: String,
    /** Übersetzt der Controller, bevor die Antwort als JSON an die Seite geht. */
    val message: de.topicelite.admin_panel.i18n.UiMessage,
)

/**
 * Was beim Fahrzeug-Löschen mit einer Fundstelle passiert (`FiveMVehicleDeleteService`).
 *
 * - `FORCED` — fällt immer mit: `owned_vehicles` (samt Props-JSON, Kofferraum, Handschuhfach) und
 *   `vehicle_parking.tuning`. Ohne sie wäre es kein Löschen.
 * - `OPTIONAL` — eigene Kennzeichen-Spalte in einer anderen Tabelle; Zeile wird gelöscht, außer der
 *   Admin wählt sie im Modal ab. Abwählbar, weil ein Kennzeichen dort zu einem **anderen**
 *   Fahrzeug gehören kann (`lunar_jobscreator_vehicles`, `hex_camper`, …).
 * - `UNTOUCHED` — das Kennzeichen steckt nur eingebettet in einem größeren Wert (Fahrzeugschlüssel
 *   in `ox_inventory.data`); die Zeile ist ein ganzes Lager und bleibt stehen.
 */
enum class VehicleDeleteMode { FORCED, OPTIONAL, UNTOUCHED }

data class VehicleDeleteTarget(val occurrence: PlateOccurrence, val mode: VehicleDeleteMode)

/** Ergebnis des Fahrzeug-Löschens; `message` übersetzt der Controller für das Flash-Attribut. */
data class VehicleDeleteResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val plate: String? = null,
    val deletedRows: Int = 0,
    val tables: Set<String> = emptySet(),
    val backupFileName: String? = null,
)

/** Ergebnis des Kennzeichen-Wechsels; `message` übersetzt der Controller für das Flash-Attribut. */
data class PlateChangeResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val oldPlate: String? = null,
    val newPlate: String? = null,
    val affectedRows: Int = 0,
    val tables: Set<String> = emptySet(),
    val backupFileName: String? = null,
)
