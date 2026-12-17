package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.GameVehicleRepository
import de.topicelite.admin_panel.gameschema.PlateRules
import de.topicelite.admin_panel.gameschema.PlateSettings
import de.topicelite.admin_panel.gameschema.ReferenceEntry
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.ResolvedField
import de.topicelite.admin_panel.gameschema.VehicleEntity
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.PlateChangeResult
import de.topicelite.admin_panel.models.fiveMDatabase.PlateCheckResult
import de.topicelite.admin_panel.models.fiveMDatabase.PlateOccurrence
import de.topicelite.admin_panel.models.fiveMDatabase.PlateScanResult
import de.topicelite.admin_panel.models.fiveMDatabase.VehicleDetailModel
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.utils.LogRedaction
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.io.IOException
import java.nio.file.Path

/**
 * Changes a vehicle's plate across the whole game database, not only in the vehicle table. There is no
 * foreign key on the plate and it is also embedded in JSON (vehicle props, tuning, item metadata), so
 * [PlateScanner] finds the locations at runtime.
 *
 * Order (critical): load the stored vehicle, check the target plate, **one** scan for old and new,
 * conflict ⇒ abort, SQL backup as abort point, transaction with verification (leftover ⇒ rollback),
 * update the `ox_inventory` cache, note in the user record.
 *
 * Comparison, longest plate and the places that stay come from the plate settings of the main server
 * ([PlateSettings]); without settings the defaults apply.
 */
@Service
class FiveMVehiclePlateService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMVehicleService: FiveMVehicleService,
    private val fiveMApiService: FiveMApiService,
    private val sqlBackupService: FiveMSqlBackupService,
    private val userNoteService: UserNoteService,
    private val schemas: GameSchemaService,
    private val vehicles: GameVehicleRepository,
    private val settings: PlateSettings,
    private val primary: PrimaryServer,
    private val databases: GameDatabases,
    private val gameDataAudit: GameDataAuditTrail,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /** A scanner with the rules in force now (the settings are read fresh for every action). */
    private fun scanner(rules: PlateRules = rules()): PlateScanner =
        PlateScanner({ primary.get()?.let(databases::of) }, { plateReferences() }, rules.comparison)

    /** The plate settings of the main server. */
    fun rules(): PlateRules = settings.forPrimary()

    companion object {
        /** Plates consist only of letters, digits and spaces. */
        private val PLATE_REGEX = Regex("^[A-Za-z0-9 ]+$")
    }

    /**
     * Vehicle table and plate column of the main server (`vehicle.plate` of the schema mapping); `null` without a
     * mapping. Names only from there, never from a constant (`docs/game-database.md`).
     */
    fun vehicleKey(): ResolvedField? = schemas.forPrimary().resolve(VehicleEntity.plate)?.takeIf { it.json == null }

    /**
     * The plate reference list of the main server's mapping. It adds what the scan cannot find by itself
     * (columns without `plate` in their name, plates in other scripts' JSON) and names the columns to leave out
     * (`ignored`). The scan rules stay as they are.
     */
    fun plateReferences(): List<ReferenceEntry> = schemas.forPrimary().references(ReferenceKind.PLATE)

    /** Trims the outside; the inner spelling stays as the admin typed it. */
    fun normalize(input: String?): String = input?.trim().orEmpty()

    /**
     * Checks a desired plate **without** changing anything (live check in the input field). It only
     * queries columns with `plate` in their name because it answers on every keystroke; the full check
     * runs again in [changePlate].
     */
    fun checkCandidate(candidate: String?, currentPlate: String, rules: PlateRules = rules()): PlateCheckResult {
        val plate = normalize(candidate)
        formatProblem(plate, currentPlate, rules)?.let { return PlateCheckResult(false, plate, it) }

        val taken = scanner(rules).quickConflicts(plate)
            ?: return PlateCheckResult(false, plate, UiMessage("fivem.plate.check.db"))
        return if (taken.isEmpty()) {
            PlateCheckResult(true, plate, UiMessage("fivem.plate.check.free", plate))
        } else {
            PlateCheckResult(false, plate, UiMessage("fivem.plate.check.taken", plate, taken.joinToString(", ")))
        }
    }

    private fun formatProblem(plate: String, currentPlate: String, rules: PlateRules): UiMessage? = when {
        plate.isEmpty() -> UiMessage("fivem.plate.check.empty")
        plate.length > rules.format.maxLength -> UiMessage("fivem.plate.check.too-long", rules.format.maxLength)
        !PLATE_REGEX.matches(plate) -> UiMessage("fivem.plate.check.chars")
        rules.comparison.same(plate, currentPlate) -> UiMessage("fivem.plate.check.same")
        else -> null
    }

    /**
     * Scans the **whole** game database for [plates] in one pass.
     *
     * @return plate → locations; `null` when the database is unreachable.
     */
    fun scanPlates(plates: List<String>): Map<String, PlateScanResult>? = scanner().scan(plates)

    /**
     * Places a plate change always takes along (vehicle row, `record` references) — the same ones deleting a
     * vehicle always deletes.
     */
    fun forcedLabels(): Set<String> = PlateScanner.forcedLabels(schemas.forPrimary())

    /** `PLATE` references with role `foreign`: a plate change leaves them alone. */
    fun foreignLabels(): Set<String> = PlateScanner.foreignLabels(schemas.forPrimary())

    /**
     * Whether a plate change rewrites [occurrence] — for the preview in the dialog and the change itself: the vehicle
     * row always, `foreign` references and the places unticked in the settings never.
     */
    fun rewrites(
        occurrence: PlateOccurrence,
        rules: PlateRules = rules(),
        forced: Set<String> = forcedLabels(),
        foreign: Set<String> = foreignLabels(),
    ): Boolean = rules.rewrites(occurrence.label, forced, foreign)

    /**
     * @param affectedUser panel user of the owner for the `UserNote`; `null` is allowed (fleet vehicle
     *   or no panel account), the audit text then goes to the panel audit log.
     */
    fun changePlate(
        currentPlate: String,
        requestedPlate: String?,
        affectedUser: User?,
        fromUser: User,
    ): PlateChangeResult {
        val vehicle = fiveMVehicleService.getVehicleDetail(currentPlate) ?: return notFound(currentPlate)
        // Out on the map an entity with the old plate would stay in the world; impounded, an impound record hangs on it.
        if (!vehicle.stored || vehicle.isImpounded) {
            return refused(UiMessage("fivem.plate.change.not-stored", currentPlate, UiMessage(vehicle.stateKey)))
        }
        val key = vehicleKey() ?: return refused(UiMessage("fivem.plate.change.not-mapped"))
        // Spelling from the database: `REPLACE()` is case-sensitive, the game database is not.
        val oldPlate = vehicles.find(currentPlate)?.plate ?: return notFound(currentPlate)

        val rules = rules()
        val scanner = scanner(rules)
        val newPlate = normalize(requestedPlate)
        val check = checkCandidate(newPlate, oldPlate, rules)
        if (!check.ok) return refused(UiMessage("fivem.common.error", check.message))

        val scans = scanner.scan(listOf(oldPlate, newPlate)) ?: return refused(UiMessage("fivem.plate.change.db"))
        val oldScan = scans[oldPlate] ?: return refused(UiMessage("fivem.plate.change.scan-incomplete"))
        val newScan = scans[newPlate] ?: return refused(UiMessage("fivem.plate.change.scan-incomplete"))
        conflict(newPlate, newScan)?.let { return refused(it) }
        val schema = schemas.forPrimary()
        stashConflict(newPlate, schema)?.let { return refused(it) }
        if (!stillInVehicleTable(oldScan, key)) {
            return refused(UiMessage("fivem.plate.change.gone", oldPlate, key.table.name))
        }

        // What the server keeps (setting "places") stays out of backup, rewrite and verification.
        val forced = forcedLabels()
        val foreign = foreignLabels()
        val (toRewrite, kept) = oldScan.occurrences.partition { rewrites(it, rules, forced, foreign) }
        val backupFile = backup(oldPlate, newPlate, toRewrite, oldScan, vehicle, fromUser, scanner, VehicleStashRows.scopes(schema, oldPlate))
            ?: return refused(UiMessage("fivem.common.backup-failed.changed"))
        val backupName = backupFile.fileName.toString()
        val (affectedRows, tables) = rewrite(oldPlate, newPlate, toRewrite, scanner, VehicleStashRows.renames(schema, oldPlate, newPlate))
            ?: return PlateChangeResult(
                false,
                UiMessage("fivem.plate.change.rolled-back", backupName),
                oldPlate = oldPlate,
                backupFileName = backupName,
            )

        // Without this call ox_inventory would write trunk and glovebox back to the old plate.
        val cacheSynced = fiveMApiService.updateVehiclePlateViaFivem(oldPlate, newPlate)
        // Full plates, owner and backup file are in the note; the log line masks the plates.
        logger.info(
            "[PLATE-CHANGE] {} -> {} | {} rows in {} tables | ox_inventory cache: {} | left as is: {}",
            LogRedaction.plate(oldPlate), LogRedaction.plate(newPlate), affectedRows, tables.size,
            if (cacheSynced) "updated" else "NOT reachable", kept.map { it.label },
        )
        val noteHint = writeNote(oldPlate, newPlate, vehicle, affectedRows, tables, kept, backupFile, affectedUser, fromUser)
        val cacheHint = if (cacheSynced) null else UiMessage("fivem.plate.hint.cache")
        val keptHint = if (kept.isEmpty()) null else UiMessage("fivem.plate.hint.kept", kept.joinToString(", ") { it.label })
        val message = listOfNotNull(cacheHint, keptHint, noteHint).fold(
            UiMessage("fivem.plate.changed", oldPlate, newPlate, tables.size, affectedRows, backupName)
        ) { withHints, hint -> UiMessage("fivem.common.with-hint", withHints, hint) }

        return PlateChangeResult(
            success = true,
            message = message,
            oldPlate = oldPlate,
            newPlate = newPlate,
            affectedRows = affectedRows,
            tables = tables,
            backupFileName = backupName,
        )
    }

    private fun notFound(plate: String) = refused(UiMessage("fivem.vehicle.error.not-found", plate))

    private fun refused(message: UiMessage) = PlateChangeResult(false, message)

    /**
     * Taken means more than "in the vehicle table": an orphaned tuning or workshop entry would attach
     * foreign data to the vehicle.
     */
    private fun conflict(newPlate: String, newScan: PlateScanResult): UiMessage? =
        if (newScan.occurrences.isEmpty()) null
        else UiMessage("fivem.plate.change.taken", newPlate, newScan.occurrences.joinToString(", ") { "${it.label} (${it.rows})" })

    /** A stash row already named after [newPlate] (qb-inventory `trunk-<plate>`) would hand its items to the vehicle. */
    private fun stashConflict(newPlate: String, schema: de.topicelite.admin_panel.gameschema.GameSchema): UiMessage? {
        val taken = VehicleStashRows.scopes(schema, newPlate).filter { scope ->
            (fiveMMySQLService.onQueryPrepared("SELECT COUNT(*) FROM `${scope.table}` WHERE ${scope.whereSql}", *scope.params.toTypedArray()) { rs ->
                if (rs.next()) rs.getInt(1) else 0
            } ?: 0) > 0
        }
        return if (taken.isEmpty()) null
        else UiMessage("fivem.plate.change.taken", newPlate, taken.joinToString(", ") { "${it.table} (${it.params.first()})" })
    }

    private fun stillInVehicleTable(oldScan: PlateScanResult, key: ResolvedField): Boolean =
        oldScan.exactOccurrences.any { it.table.equals(key.table.name, true) && it.column.equals(key.column.name, true) }

    /** Backup of exactly the rows about to change; `null` = failed, nothing has been changed. */
    private fun backup(
        oldPlate: String,
        newPlate: String,
        toRewrite: List<PlateOccurrence>,
        oldScan: PlateScanResult,
        vehicle: VehicleDetailModel,
        fromUser: User,
        scanner: PlateScanner,
        stashScopes: List<SqlScope>,
    ): Path? = try {
        sqlBackupService.write(
            toRewrite.map { scanner.scope(it, oldPlate) } + stashScopes,
            "plate_change_${sqlBackupService.sanitizeFileName(oldPlate)}_to_${sqlBackupService.sanitizeFileName(newPlate)}_backup",
            listOf(
                "Aktion: Kennzeichen ändern ($oldPlate → $newPlate)",
                "Admin: ${fromUser.username}",
                "Besitzer: ${vehicle.ownerName ?: "—"} (${vehicle.ownerIdentifier ?: "—"})",
                "Fundstellen: ${oldScan.occurrences.size} Spalten, ${oldScan.totalRows} Zeilen, geändert: ${toRewrite.size} Spalten",
            ),
        )
    } catch (e: IOException) {
        logger.error("[PLATE-CHANGE] Backup failed — aborted BEFORE any change: ${e.message}")
        null
    }

    /**
     * Writes the new plate into all locations and checks inside the transaction whether the old one
     * remained anywhere (e.g. `REPLACE()` missed the spelling); then better change nothing than leave a
     * half-renamed vehicle.
     *
     * @return changed rows and tables; `null` = rolled back
     */
    private fun rewrite(
        oldPlate: String,
        newPlate: String,
        occurrences: List<PlateOccurrence>,
        scanner: PlateScanner,
        stashRenames: List<VehicleStashRows.Rename>,
    ): Pair<Int, Set<String>>? =
        fiveMMySQLService.inTransaction { conn ->
            var affected = 0
            val touched = sortedSetOf<String>()
            // Trunk and glovebox kept as stash rows named after the plate (qb-inventory) move along
            for (rename in stashRenames) {
                val rows = fiveMMySQLService.updateOn(conn, rename.sql, *rename.params.toTypedArray())
                if (rows > 0) {
                    affected += rows
                    touched.add(rename.sql.substringAfter("`").substringBefore("`"))
                }
            }
            for (occurrence in occurrences) {
                val spellings = if (occurrence.embedded) scanner.embeddedSpellingsIn(conn, occurrence, oldPlate) + oldPlate
                else setOf(oldPlate)
                val (sql, params) = rewriteStatement(occurrence, oldPlate, newPlate, spellings.sorted(), scanner)
                val rows = fiveMMySQLService.updateOn(conn, sql, *params.toTypedArray())
                if (rows > 0) {
                    affected += rows
                    touched.add(occurrence.table)
                }
            }
            val leftovers = scanner.remainingIn(conn, occurrences, oldPlate)
            if (leftovers.isNotEmpty()) {
                throw IllegalStateException(
                    "Verifikation fehlgeschlagen — altes Kennzeichen $oldPlate steht noch in: " +
                        leftovers.sorted().joinToString(", ")
                )
            }
            affected to touched.toSet()
        }

    /**
     * Exact: set the value. Embedded: replace every occurrence via `REPLACE()` in the rows the scan
     * condition hits; the vehicle JSON holds the plate several times, in every spelling of [spellings]
     * (`REPLACE()` is case-sensitive, the scan is not).
     */
    private fun rewriteStatement(
        occurrence: PlateOccurrence,
        oldPlate: String,
        newPlate: String,
        spellings: List<String>,
        scanner: PlateScanner,
    ): Pair<String, List<Any>> {
        val scope = scanner.scope(occurrence, oldPlate)
        val column = "`${occurrence.column}`"
        return if (occurrence.embedded) {
            val (replaced, replaceParams) = PlateScanner.replaceAll(occurrence.column, spellings, newPlate)
            "UPDATE `${occurrence.table}` SET $column = $replaced WHERE ${scope.whereSql}" to replaceParams + scope.params
        } else {
            "UPDATE `${occurrence.table}` SET $column = ? WHERE ${scope.whereSql}" to listOf<Any>(newPlate) + scope.params
        }
    }

    /** Without a panel user the note goes to the panel audit log (`GameDataAuditTrail`) and a hint is returned. */
    private fun writeNote(
        oldPlate: String,
        newPlate: String,
        vehicle: VehicleDetailModel,
        affectedRows: Int,
        tables: Set<String>,
        kept: List<PlateOccurrence>,
        backupFile: Path,
        affectedUser: User?,
        fromUser: User,
    ): UiMessage? {
        val keptLine = if (kept.isEmpty()) "" else "\nStehen gelassen (Einstellung): ${kept.joinToString(", ") { it.label }}"
        val noteText = """Kennzeichen geändert: $oldPlate → $newPlate
Fahrzeug: ${vehicle.spawnname ?: "—"} | Besitzer: ${vehicle.ownerName ?: "—"} (${vehicle.ownerIdentifier ?: "—"})
Betroffene Tabellen: ${tables.size} | Datensätze: $affectedRows
Backup: ${backupFile.fileName}
Tabellen: ${tables.joinToString(", ")}""" + keptLine
        if (affectedUser == null) {
            gameDataAudit.vehicleNoteWithoutUser(newPlate, noteText, fromUser)
            logger.info("[PLATE-CHANGE] No panel user for vehicle {} — note kept in the panel audit log", LogRedaction.plate(newPlate))
            return UiMessage("fivem.plate.hint.no-owner-user")
        }
        userNoteService.save(UserNote(affectedUser = affectedUser, fromUser = fromUser, note = noteText))
        return null
    }
}
