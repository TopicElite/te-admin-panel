package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.GameTestDatabases
import de.topicelite.admin_panel.gameschema.PlateComparison
import de.topicelite.admin_panel.gameschema.ReferenceEntry
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.SqlIdentifier
import de.topicelite.admin_panel.gameserver.GameDatabase
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.models.fiveMDatabase.PlateOccurrence
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The plate scan against a real MariaDB (`gameschema/plates.sql`) under each comparison of the plate settings: case,
 * spaces at the edges, the binary comparison and the `(?-i)` regex run on the database itself.
 */
@Testcontainers(disabledWithoutDocker = true)
class PlateScannerDbTest {
    private val database by lazy { GameDatabase(GameServer(key = "plates"), GameTestDatabases.dataSource("plates")) }
    private val evidence = ReferenceEntry(ReferenceKind.PLATE, SqlIdentifier.of("evidence_records"), SqlIdentifier.of("target_ref"))

    private fun scanner(rule: PlateComparison, references: List<ReferenceEntry> = emptyList()) =
        PlateScanner({ database }, { references }, rule)

    private fun places(rule: PlateComparison, plate: String, references: List<ReferenceEntry> = emptyList()): Map<String, Int> {
        val result = assertNotNull(scanner(rule, references).scan(listOf(plate)))[plate]
        return assertNotNull(result).occurrences.associate { it.label to it.rows }
    }

    @Test
    fun `without case every spelling counts, the snapshot table stays out`() {
        assertEquals(
            mapOf("owned_vehicles.plate" to 1, "vehicle_tuning.plate" to 1, "owned_vehicles.vehicle" to 1),
            places(PlateComparison.DEFAULT, "ab12cd"),
        )
    }

    @Test
    fun `with case only the exact spelling counts, also inside JSON`() {
        assertEquals(mapOf("owned_vehicles.plate" to 1), places(PlateComparison(ignoreCase = false), "ab12cd"))
        assertEquals(
            mapOf("vehicle_tuning.plate" to 1, "owned_vehicles.vehicle" to 1),
            places(PlateComparison(ignoreCase = false), "AB12CD"),
            "the vehicle row holds ab12cd and is no hit for AB12CD",
        )
    }

    @Test
    fun `spaces at the edges count unless the setting ignores them`() {
        assertEquals(mapOf("owned_vehicles.plate" to 1), places(PlateComparison.DEFAULT, "XY 99"))
        assertEquals(
            mapOf("owned_vehicles.plate" to 1, "vehicle_tuning.plate" to 1, "owned_vehicles.vehicle" to 1),
            places(PlateComparison(trimEdges = true), "XY 99"),
        )
    }

    @Test
    fun `a column without plate in its name is found as a reference, a longer plate is no hit`() {
        assertEquals(mapOf("owned_vehicles.plate" to 1, "owned_vehicles.vehicle" to 1), places(PlateComparison.DEFAULT, "KING"))
        assertEquals(
            mapOf("owned_vehicles.plate" to 1, "evidence_records.target_ref" to 1, "owned_vehicles.vehicle" to 1),
            places(PlateComparison.DEFAULT, "KING", listOf(evidence)),
        )
    }

    @Test
    fun `spellings and leftovers on the transaction follow the comparison`() {
        val props = PlateOccurrence("owned_vehicles", "vehicle", 1, embedded = true)
        val tuning = PlateOccurrence("vehicle_tuning", "plate", 1, embedded = false)
        val result = database.inTransaction { conn ->
            val withoutCase = scanner(PlateComparison.DEFAULT)
            val withCase = scanner(PlateComparison(ignoreCase = false))
            listOf(
                withoutCase.embeddedSpellingsIn(conn, props, "ab12cd"),
                withCase.embeddedSpellingsIn(conn, props, "ab12cd"),
                withoutCase.remainingIn(conn, listOf(props, tuning), "ab12cd"),
                withCase.remainingIn(conn, listOf(props, tuning), "ab12cd"),
            )
        }
        assertEquals(listOf(setOf("AB12CD"), emptySet(), setOf("owned_vehicles.vehicle", "vehicle_tuning.plate"), emptySet()), result)
    }

    @Test
    fun `the quick check uses the comparison too`() {
        assertEquals(listOf("owned_vehicles", "vehicle_tuning"), scanner(PlateComparison.DEFAULT).quickConflicts("AB12CD"))
        assertEquals(listOf("vehicle_tuning"), scanner(PlateComparison(ignoreCase = false)).quickConflicts("AB12CD"))
    }
}
