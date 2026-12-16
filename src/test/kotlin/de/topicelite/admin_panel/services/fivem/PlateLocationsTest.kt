package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.PlateRules
import de.topicelite.admin_panel.gameschema.ReferenceEntry
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.ReferenceMatch
import de.topicelite.admin_panel.gameschema.ReferenceRole
import de.topicelite.admin_panel.gameschema.SqlIdentifier
import de.topicelite.admin_panel.models.fiveMDatabase.PlateOccurrence
import kotlin.test.Test
import kotlin.test.assertEquals

class PlateLocationsTest {

    private fun ref(table: String, column: String, match: ReferenceMatch = ReferenceMatch.EXACT, role: ReferenceRole = ReferenceRole.OWN) =
        ReferenceEntry(ReferenceKind.PLATE, SqlIdentifier.of(table), SqlIdentifier.of(column), match, role)

    @Test
    fun `hits are merged per column, kept places and references without a hit are listed too`() {
        val occurrences = listOf(
            PlateOccurrence("owned_vehicles", "plate", 1, embedded = false),
            PlateOccurrence("vehicle_tuning", "plate", 2, embedded = false),
            PlateOccurrence("owned_vehicles", "plate", 1, embedded = false),
            PlateOccurrence("vehicle_tuning", "plate", 1, embedded = false),
        )
        val references = listOf(
            ref("owned_vehicles", "plate", role = ReferenceRole.RECORD),
            ref("ox_inventory", "data", ReferenceMatch.EMBEDDED),
            ref("phone_backup", "plate", role = ReferenceRole.IGNORED),
            ref("zz_rentals", "plate", role = ReferenceRole.FOREIGN),
        )
        val rules = PlateRules(keptColumns = setOf("evidence_records.target_ref", "vehicle_tuning.plate"))

        val locations = PlateLocations.locations(occurrences, references, setOf("owned_vehicles.plate"), rules)

        assertEquals(
            listOf(
                listOf("owned_vehicles.plate", 2, 2, true, true),
                listOf("vehicle_tuning.plate", 2, 3, false, false),
                listOf("evidence_records.target_ref", 0, 0, false, false),
                listOf("ox_inventory.data", 0, 0, false, true),
                listOf("zz_rentals.plate", 0, 0, false, false),
            ),
            locations.map { listOf(it.label, it.plates, it.rows, it.forced, it.rewritten) },
            "forced first, then hits, then the rest by name; the ignored reference is not searched and not listed",
        )
        assertEquals(true, locations.single { it.label == "ox_inventory.data" }.embedded)
        assertEquals(listOf("owned_vehicles.plate", "zz_rentals.plate"), locations.filter { it.fixed }.map { it.label }, "foreign: decided by the reference list")
    }
}
