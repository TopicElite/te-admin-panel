package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.PlateRules
import de.topicelite.admin_panel.gameschema.PlateSettings
import de.topicelite.admin_panel.gameschema.ReferenceEntry
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.ReferenceMatch
import de.topicelite.admin_panel.gameschema.ReferenceRole
import de.topicelite.admin_panel.gameschema.VehicleEntity
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.models.fiveMDatabase.PlateOccurrence
import org.springframework.stereotype.Service

/**
 * One place where plates of a server stand, for the list in the plate settings.
 *
 * @param plates how many of the sampled plates were found here (`0` = only listed because it is kept or a reference)
 * @param rows rows with one of the sampled plates
 * @param entry the reference entry that names the place, for its readable note; `null` = found by the scan alone
 * @param forced the vehicle row or a `record` reference: always moves, cannot be deselected
 * @param foreign a reference with role `foreign`: never moves, the reference list decides, not the box
 * @param rewritten what a plate change does with it under the current settings
 */
data class PlateLocation(
    val table: String,
    val column: String,
    val embedded: Boolean,
    val plates: Int,
    val rows: Int,
    val entry: ReferenceEntry?,
    val forced: Boolean,
    val foreign: Boolean,
    val rewritten: Boolean,
) {
    val label: String get() = "$table.$column"

    /** The box is fixed: the vehicle row and `foreign` references are decided elsewhere. */
    val fixed: Boolean get() = forced || foreign
}

/** The result of [PlateLocations.survey]; [sampled] plates were looked for in [scannedColumns] columns. */
data class PlateSurvey(val sampled: Int, val scannedColumns: Int, val locations: List<PlateLocation>)

/**
 * Finds where plates stand in the game database of a server, for the plate settings: a sample of real plates from
 * the vehicle table goes through the same scan as a plate change ([PlateScanner], with the server's comparison).
 * Read only. Listed are the places with a hit, every kept place and every plate reference, so a place can always be
 * switched back on.
 */
@Service
class PlateLocations(
    private val databases: GameDatabases,
    private val schemas: GameSchemaService,
    private val settings: PlateSettings,
) {
    /** `null` = the database is not reachable or the vehicle table is not mapped. */
    fun survey(server: GameServer, sampleSize: Int = SAMPLE_SIZE): PlateSurvey? {
        val schema = schemas.schemaOf(server)
        val rules = settings.of(server)
        val references = schema.references(ReferenceKind.PLATE)
        val scanner = PlateScanner({ databases.of(server) }, { references }, rules.comparison)
        val samples = samplePlates(server, sampleSize) ?: return null
        val scans = scanner.scan(samples) ?: return null
        val forced = PlateScanner.forcedLabels(schema)
        return PlateSurvey(samples.size, scans.values.firstOrNull()?.scannedColumns ?: 0, locations(scans.values.flatMap { it.occurrences }, references, forced, rules))
    }

    /** The places of [server] that always move (vehicle row, `record` references); never stored as kept. */
    fun forcedLabels(server: GameServer): Set<String> = PlateScanner.forcedLabels(schemas.schemaOf(server))

    /** Random plates of the vehicle table; `null` = not mapped or not reachable. */
    private fun samplePlates(server: GameServer, size: Int): List<String>? {
        val key = schemas.schemaOf(server).resolve(VehicleEntity.plate)?.takeIf { it.json == null } ?: return null
        val database = databases.of(server) ?: return null
        return database.query(
            "SELECT ${key.column.quoted} FROM ${key.table.quoted} WHERE ${key.column.quoted} IS NOT NULL ORDER BY RAND() LIMIT ?",
            size,
        ) { rs -> buildList { while (rs.next()) rs.getString(1)?.takeIf { it.isNotBlank() }?.let(::add) } }?.distinct()
    }

    companion object {
        /** Enough plates to hit the usual places (tuning, garage, keys), few enough for one scan of seconds. */
        const val SAMPLE_SIZE = 15

        /** Merges the occurrences of all sampled plates per column and adds kept places and references without a hit. */
        fun locations(
            occurrences: List<PlateOccurrence>,
            references: List<ReferenceEntry>,
            forced: Set<String>,
            rules: PlateRules,
        ): List<PlateLocation> {
            val byLabel = references.associateBy { it.label }
            val foreign = references.filter { it.role == ReferenceRole.FOREIGN }.map { it.label }.toSet()
            fun location(label: String, embedded: Boolean, plates: Int, rows: Int) = PlateLocation(
                label.substringBefore('.'), label.substringAfter('.'), embedded, plates, rows, byLabel[label],
                label in forced, label in foreign && label !in forced, rules.rewrites(label, forced, foreign),
            )
            val found = occurrences.groupBy { it.label }.map { (label, hits) ->
                location(label, hits.first().embedded, hits.size, hits.sumOf { it.rows })
            }
            val seen = found.map { it.label }.toSet()
            // Ignored references are not searched at all; listing them would suggest a plate change could move them.
            val searched = references.filter { it.role != ReferenceRole.IGNORED }.map { it.label }
            val listed = (rules.keptColumns + searched).filter { it !in seen }.distinct().map { label ->
                location(label, byLabel[label]?.match == ReferenceMatch.EMBEDDED, 0, 0)
            }
            return (found + listed).sortedWith(compareBy({ !it.forced }, { it.plates == 0 }, { it.table }, { it.column }))
        }
    }
}
