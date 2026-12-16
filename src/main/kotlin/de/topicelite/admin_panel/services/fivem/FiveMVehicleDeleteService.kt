package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.GameVehicleRepository
import de.topicelite.admin_panel.gameschema.PlateComparison
import de.topicelite.admin_panel.gameschema.ResolvedField
import de.topicelite.admin_panel.gameschema.VehicleEntity
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.PlateOccurrence
import de.topicelite.admin_panel.models.fiveMDatabase.PlateScanResult
import de.topicelite.admin_panel.models.fiveMDatabase.VehicleDeleteMode
import de.topicelite.admin_panel.models.fiveMDatabase.VehicleDeleteResult
import de.topicelite.admin_panel.models.fiveMDatabase.VehicleDeleteTarget
import de.topicelite.admin_panel.models.fiveMDatabase.VehicleDetailModel
import de.topicelite.admin_panel.utils.LogRedaction
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.io.IOException
import java.nio.file.Path

/**
 * Löscht ein Spielerfahrzeug aus der Game-DB — die Fahrzeugzeile und alles, was am Kennzeichen hängt.
 * Auf dem Kennzeichen liegt kein Fremdschlüssel; die Fundstellen kommen deshalb aus demselben
 * Laufzeit-Scan wie beim Kennzeichen-Wechsel ([FiveMVehiclePlateService.scanPlates]).
 *
 * Was fällt, sagt [VehicleDeleteMode]: immer die Fahrzeugzeile und die `record`-Verweise, abwählbar jede
 * andere exakte Fundstelle (Kennzeichen sind nicht über alle Systeme hinweg eindeutig), nie die
 * eingebetteten außerhalb dieser Zeilen. Places the server keeps on a plate change
 * ([de.topicelite.admin_panel.gameschema.PlateRules.keptColumns]) start unticked in the preview.
 *
 * Reihenfolge (kritisch): ausgeparkt ⇒ erst der FiveM-Server, Scan und
 * Einteilung, Fremdschlüssel-Sperre, SQL-Backup als Abbruchpunkt, Transaktion (Fahrzeug zuerst und
 * nur im gelesenen `stored`-Zustand) mit Verifikation.
 */
@Service
class FiveMVehicleDeleteService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMVehicleService: FiveMVehicleService,
    private val plateService: FiveMVehiclePlateService,
    private val fiveMApiService: FiveMApiService,
    private val sqlBackupService: FiveMSqlBackupService,
    private val vehicles: GameVehicleRepository,
    private val schemas: GameSchemaService,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Sorts the places — the basis of the preview in the dialog **and** of the delete itself. Always deleted: the
     * vehicle row (`vehicle.plate`) and every place the reference list names as `record`
     * ([FiveMVehiclePlateService.forcedLabels], the same set as for a plate change).
     */
    fun classify(scan: PlateScanResult): List<VehicleDeleteTarget> {
        val forced = if (plateService.vehicleKey() == null) emptySet() else plateService.forcedLabels()
        return scan.occurrences.map { occ -> VehicleDeleteTarget(occ, mode(occ, forced)) }
    }

    /** Places the preview starts unticked: what the server also keeps on a plate change. */
    fun keptByDefault(): Set<String> = plateService.rules().keptColumns

    private fun mode(occ: PlateOccurrence, forced: Set<String>): VehicleDeleteMode =
        when {
            occ.label in forced -> VehicleDeleteMode.FORCED
            !occ.embedded -> VehicleDeleteMode.OPTIONAL
            else -> VehicleDeleteMode.UNTOUCHED
        }

    /** Vorschau fürs Modal; `null` = Game-DB nicht erreichbar. */
    fun preview(plate: String): List<VehicleDeleteTarget>? =
        plateService.scanPlates(listOf(plate.trim()))?.get(plate.trim())?.let { classify(it) }

    /**
     * @param keep Labels (`tabelle.spalte`) der abwählbaren Fundstellen, die stehen bleiben sollen.
     *   FORCED-Fundstellen darin werden ignoriert.
     */
    fun deleteVehicle(plate: String, keep: Set<String>, fromUser: User): VehicleDeleteResult {
        val vehicle = fiveMVehicleService.getVehicleDetail(plate) ?: return notFound(plate)
        // Nur der Server kommt an ein fahrendes Auto heran: die Route parkt ein und entfernt das Entity.
        if (!vehicle.stored && !vehicle.isImpounded && !fiveMApiService.storeVehicleViaFivem(vehicle.plate)) {
            return refused(UiMessage("fivem.vehicle.delete.out-unreachable", vehicle.plate))
        }

        val key = plateService.vehicleKey()
        val storedColumn = schemas.forPrimary().resolve(VehicleEntity.stored)?.takeIf { it.json == null }
        if (key == null || storedColumn == null) return refused(UiMessage("fivem.vehicle.delete.not-mapped"))
        // Schreibweise und Zustand aus der DB: nach dem Einparken muss hier `stored = 1` stehen.
        val row = vehicles.find(vehicle.plate) ?: return notFound(plate)
        val dbPlate = row.plate
        val stored = row.stored ?: 0
        if (stored == 0) return refused(UiMessage("fivem.vehicle.delete.still-out", dbPlate))

        val comparison = plateService.rules().comparison
        val scan = plateService.scanPlates(listOf(dbPlate))?.get(dbPlate)
            ?: return refused(UiMessage("fivem.vehicle.delete.db"))
        val targets = classify(scan)
        if (targets.none { it.occurrence.label == key.label }) {
            return refused(UiMessage("fivem.vehicle.delete.gone", dbPlate, key.table.name))
        }
        val toDelete = selectForDeletion(targets, keep, key)
        val kept = targets.filter { it.mode == VehicleDeleteMode.OPTIONAL && it.occurrence.label in keep }
            .map { it.occurrence.label }

        foreignKeyRefusal(toDelete)?.let { return refused(it) }
        val stashScopes = VehicleStashRows.scopes(schemas.forPrimary(), dbPlate)
        val backupFile = backup(dbPlate, toDelete, kept, vehicle, fromUser, comparison, stashScopes)
            ?: return refused(UiMessage("fivem.common.backup-failed.deleted"))
        val backupName = backupFile.fileName.toString()

        val (deletedRows, touchedTables) = when (val outcome = deleteAll(dbPlate, stored, toDelete, key, storedColumn, comparison, stashScopes)) {
            is DeleteOutcome.Done -> outcome
            is DeleteOutcome.RolledBack -> return VehicleDeleteResult(
                false,
                outcome.reason?.let { UiMessage("fivem.vehicle.delete.rolled-back.reason", it, backupName) }
                    ?: UiMessage("fivem.vehicle.delete.rolled-back", backupName),
                plate = dbPlate,
                backupFileName = backupName,
            )
        }

        val untouched = targets.filter { it.mode == VehicleDeleteMode.UNTOUCHED }.map { it.occurrence.label }
        logger.info(
            "[VEHICLE-DELETE] {} deleted by {} | {} rows in {} tables | deselected: {} | untouched: {}",
            LogRedaction.plate(dbPlate), fromUser.username, deletedRows, touchedTables.size, kept, untouched,
        )

        val done = UiMessage("fivem.vehicle.delete.done", dbPlate, touchedTables.size, deletedRows, backupName)
        return VehicleDeleteResult(
            success = true,
            message = if (kept.isEmpty()) done else UiMessage("fivem.vehicle.delete.done.kept", done, kept.joinToString(", ")),
            plate = dbPlate,
            deletedRows = deletedRows,
            tables = touchedTables,
            backupFileName = backupName,
        )
    }

    private fun notFound(plate: String) = refused(UiMessage("fivem.vehicle.error.not-found", plate))

    private fun refused(message: UiMessage) = VehicleDeleteResult(false, message)

    /**
     * Was wirklich gelöscht wird: die FORCED-Zeilen ohne die `record`-Spalten der Fahrzeugtabelle (sie
     * fallen mit der Fahrzeugzeile) und alle nicht abgewählten OPTIONAL-Zeilen.
     */
    private fun selectForDeletion(targets: List<VehicleDeleteTarget>, keep: Set<String>, key: ResolvedField): List<PlateOccurrence> =
        targets.filter {
            when (it.mode) {
                VehicleDeleteMode.FORCED -> it.occurrence.label == key.label || !it.occurrence.table.equals(key.table.name, true)
                VehicleDeleteMode.OPTIONAL -> it.occurrence.label !in keep
                VehicleDeleteMode.UNTOUCHED -> false
            }
        }.map { it.occurrence }

    /** Eine `ON DELETE CASCADE` auf eine der Tabellen löschte am Backup vorbei. */
    private fun foreignKeyRefusal(toDelete: List<PlateOccurrence>): UiMessage? {
        val referencing = referencingForeignKeys(toDelete.map { it.table }.distinct())
            ?: return UiMessage("fivem.vehicle.delete.fk-check")
        return if (referencing.isEmpty()) null else UiMessage("fivem.vehicle.delete.fk", referencing.joinToString(", "))
    }

    /** SQL-Backup der zu löschenden Zeilen; `null` = gescheitert, nichts ist verändert. */
    private fun backup(
        dbPlate: String,
        toDelete: List<PlateOccurrence>,
        kept: List<String>,
        vehicle: VehicleDetailModel,
        fromUser: User,
        comparison: PlateComparison,
        stashScopes: List<SqlScope>,
    ): Path? = try {
        sqlBackupService.write(
            toDelete.map { PlateScanner.scope(it, dbPlate, comparison) } + stashScopes,
            "vehicle_delete_${sqlBackupService.sanitizeFileName(dbPlate)}_backup",
            listOf(
                "Aktion: Fahrzeug löschen ($dbPlate, ${vehicle.spawnname ?: "—"})",
                "Admin: ${fromUser.username}",
                "Besitzer: ${vehicle.ownerName ?: "—"} (${vehicle.ownerIdentifier ?: "—"})",
                "Gelöscht: ${toDelete.joinToString(", ") { it.label }}",
                "Abgewählt: ${kept.joinToString(", ").ifEmpty { "—" }}",
            ),
            strict = true,
        )
    } catch (e: IOException) {
        logger.error("[VEHICLE-DELETE] Backup failed — aborted BEFORE any change: ${e.message}")
        null
    }

    private sealed interface DeleteOutcome {
        data class Done(val rows: Int, val tables: Set<String>) : DeleteOutcome
        /** [reason] fehlt, wenn die Datenbank selbst scheiterte. */
        data class RolledBack(val reason: UiMessage?) : DeleteOutcome
    }

    /**
     * Löscht in einer Transaktion: zuerst das Fahrzeug, und nur im gelesenen Zustand — hat es jemand
     * zwischen Scan und jetzt ausgeparkt, steht es wieder in der Welt. Danach die übrigen Fundstellen
     * und die Verifikation; ein Rest ⇒ Rollback.
     */
    private fun deleteAll(
        dbPlate: String,
        stored: Int,
        toDelete: List<PlateOccurrence>,
        key: ResolvedField,
        storedColumn: ResolvedField,
        comparison: PlateComparison,
        stashScopes: List<SqlScope>,
    ): DeleteOutcome {
        var reason: UiMessage? = null
        val done = fiveMMySQLService.inTransaction { conn ->
            val vehicleRows = fiveMMySQLService.updateOn(
                conn,
                "DELETE FROM ${key.table.quoted} WHERE ${key.column.quoted} = ? AND ${storedColumn.column.quoted} = ?",
                dbPlate, stored,
            )
            if (vehicleRows != 1) {
                reason = UiMessage("fivem.vehicle.delete.state-changed", dbPlate)
                throw IllegalStateException("der Zustand von '$dbPlate' hat sich zwischenzeitlich geändert (ausgeparkt?)")
            }
            var deleted = vehicleRows
            val touched = sortedSetOf(key.table.name)
            for (occ in toDelete) {
                if (occ.label == key.label) continue
                val scope = PlateScanner.scope(occ, dbPlate, comparison)
                val rows = fiveMMySQLService.updateOn(conn, "DELETE FROM `${scope.table}` WHERE ${scope.whereSql}", *scope.params.toTypedArray())
                if (rows > 0) {
                    deleted += rows
                    touched.add(occ.table)
                }
            }

            // Trunk and glovebox kept as stash rows named after the plate (qb-inventory) go with the vehicle
            for (scope in stashScopes) {
                val rows = fiveMMySQLService.updateOn(conn, "DELETE FROM `${scope.table}` WHERE ${scope.whereSql}", *scope.params.toTypedArray())
                if (rows > 0) {
                    deleted += rows
                    touched.add(scope.table)
                }
            }

            val leftovers = toDelete.filter { occ ->
                val scope = PlateScanner.scope(occ, dbPlate, comparison)
                fiveMMySQLService.queryOn(conn, "SELECT COUNT(*) FROM `${scope.table}` WHERE ${scope.whereSql}", *scope.params.toTypedArray()) { rs ->
                    rs.next() && rs.getInt(1) > 0
                }
            }
            if (leftovers.isNotEmpty()) {
                val labels = leftovers.joinToString(", ") { it.label }
                reason = UiMessage("fivem.vehicle.delete.verify-failed", dbPlate, labels)
                throw IllegalStateException("Verifikation fehlgeschlagen — '$dbPlate' steht noch in $labels")
            }
            DeleteOutcome.Done(deleted, touched.toSet())
        }
        return done ?: DeleteOutcome.RolledBack(reason)
    }

    /**
     * Tabellen aus [tables], auf die ein Fremdschlüssel zeigt (`tabelle ← referenzierende_tabelle`).
     * `null` = DB nicht erreichbar.
     */
    private fun referencingForeignKeys(tables: List<String>): List<String>? {
        if (tables.isEmpty()) return emptyList()
        return fiveMMySQLService.onQueryPrepared(
            "SELECT DISTINCT REFERENCED_TABLE_NAME, TABLE_NAME FROM information_schema.key_column_usage " +
                "WHERE TABLE_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME IN (${tables.joinToString(", ") { "?" }})",
            *tables.toTypedArray(),
        ) { rs -> buildList { while (rs.next()) add("${rs.getString(1)} ← ${rs.getString(2)}") } }
    }
}
