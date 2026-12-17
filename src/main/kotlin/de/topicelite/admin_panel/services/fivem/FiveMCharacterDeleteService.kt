package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.LicenseIds
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.CharacterKeyColumns
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameVehicleRepository
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.CharDeleteResult
import de.topicelite.admin_panel.models.fiveMDatabase.StashedVehicle
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.utils.ConfirmName
import de.topicelite.admin_panel.utils.LogRedaction
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.io.IOException
import java.nio.file.Path

/**
 * Deletes a FiveM character completely from the game database, including the phone cascade of
 * [FiveMPhoneCascadeService]. An SQL backup of all affected rows is written before the first DELETE
 * ([FiveMSqlBackupService]). No rollback is possible (autocommit, one statement per action), so the
 * backup is the only way to restore.
 *
 * The game database has FK constraints (mainly lb-phone/lbtablet): CASCADE FKs are handled by the
 * database; RESTRICT/NO ACTION FKs block the parent DELETE while child rows exist, so the actions are
 * sorted child before parent via [FiveMPhoneCascadeService.orderByBlockingFks].
 *
 * Chosen vehicles are stashed before deletion (owner = "stash:<licenseHash>" in the mapped vehicle
 * table) and can later be assigned to a new character of the same license via [assignStashedVehicle].
 */
@Service
class FiveMCharacterDeleteService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val phoneCascadeService: FiveMPhoneCascadeService,
    private val sqlBackupService: FiveMSqlBackupService,
    private val userNoteService: UserNoteService,
    private val gameSchemas: GameSchemaService,
    private val vehicles: GameVehicleRepository,
    private val characterIds: CharacterIds,
    private val characters: GameCharacterRepository,
    private val gameDataAudit: GameDataAuditTrail,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    fun getStashedVehicles(licenseHash: String): List<StashedVehicle> {
        val hash = LicenseIds.hashOf(licenseHash) ?: return emptyList()
        return vehicles.ownedBy("stash:$hash").orEmpty().map { StashedVehicle(plate = it.plate, spawnname = it.model, modelHash = it.modelHash) }
    }

    fun assignStashedVehicle(id: CharacterId, plate: String): Boolean {
        // Only a character of the same license: the id must carry the license in the server's format
        val hash = characterIds.licenseHash(id) ?: return false
        val count = vehicles.transfer(plate, from = "stash:$hash", to = id.value) ?: 0
        if (count > 0) {
            logger.info("[CHAR-DELETE] Stashed vehicle {} assigned to {}", LogRedaction.plate(plate), characterIds.masked(id))
        }
        return count > 0
    }

    /**
     * Order is critical: read-only checks, collect phone keys (before any DELETE), stash vehicles,
     * delete plan, backup as abort point, DELETEs (errors are noted, it continues), note.
     */
    fun deleteCharacter(
        id: CharacterId,
        keepPlates: List<String>,
        confirmName: String,
        affectedUser: User?,
        fromUser: User,
    ): CharDeleteResult {
        val target = when (val checked = check(id, confirmName, affectedUser)) {
            is Checked.Refused -> return checked.result
            is Checked.Ok -> checked.target
        }
        val phoneKeys = phoneCascadeService.collectKeys(
            phoneCascadeService.getPhoneNumbers(target.identifier, target.schemaColumns), target.schemaColumns,
        )
        val stashedPlates = stashVehicles(keepPlates, target)
        val plan = phoneCascadeService.orderByBlockingFks(deletePlan(target, phoneKeys, remainingPlates(target.identifier)))

        val backupFile = try {
            writeBackup(target, plan, stashedPlates, fromUser)
        } catch (e: IOException) {
            logger.error("[CHAR-DELETE] Backup failed — aborted BEFORE deletion: ${e.message}")
            return CharDeleteResult(
                false,
                UiMessage("fivem.char.delete.backup-failed", e.message.orEmpty(), platesText(stashedPlates)),
                stashedPlates = stashedPlates,
            )
        }

        val run = runDeletes(plan)
        // Name, full key and backup file are in the note; the log line masks the key.
        logger.info(
            "[CHAR-DELETE] {} deleted: {} rows in {} tables",
            characterIds.masked(target.identifier), run.deletedRows, run.tables.size,
        )
        val noteHint = saveNote(target, run, stashedPlates, backupFile, affectedUser, fromUser)
        return result(target, run, stashedPlates, backupFile, noteHint)
    }

    /** What is known about the character before anything is written. */
    private data class DeleteTarget(
        val identifier: String,
        val licenseHash: String,
        val slot: Int,
        val firstName: String,
        val lastName: String,
        val schemaColumns: Map<String, Set<String>>,
    ) {
        val fullName: String get() = "$firstName $lastName".trim()
        val stashOwner: String get() = "stash:$licenseHash"
    }

    private sealed interface Checked {
        data class Ok(val target: DeleteTarget) : Checked
        data class Refused(val result: CharDeleteResult) : Checked
    }

    /**
     * Read-only checks. Vehicles are stashed per license, which needs the license in the id. The
     * player must not be online with any **other** character either, otherwise the phone or framework
     * writes rows during the deletion.
     */
    private fun check(id: CharacterId, confirmName: String, affectedUser: User?): Checked {
        fun refused(message: UiMessage) = Checked.Refused(CharDeleteResult(false, message))
        val format = characterIds.format()
        val hash = format.licenseHash(id.value) ?: return refused(UiMessage("fivem.char.delete.no-license"))
        val charIdentifier = id.value
        // Name through the schema mapping (ESX `users`, QBCore/Qbox `players.charinfo`)
        val charName = characters.find(id)?.let { Pair(it.firstName, it.lastName) }
            ?: return refused(UiMessage("fivem.common.char-not-found", charIdentifier))

        val fullName = "${charName.first} ${charName.second}".trim()
        if (!ConfirmName.matches(confirmName, fullName)) return refused(UiMessage("fivem.char.delete.confirm-mismatch", fullName))
        if (fiveMCharacterService.isCharOnline(id)) return refused(UiMessage("fivem.char.delete.online"))
        if (!affectedUser?.fiveMUser?.activeId.isNullOrBlank()) return refused(UiMessage("fivem.char.delete.player-online"))

        // All columns of all types: a cascade rule whose table/column is missing (phone version) is dropped.
        val schemaColumns = phoneCascadeService.getAllSchemaColumns()
        if (schemaColumns.isEmpty()) return refused(UiMessage("fivem.common.schema-failed"))
        return Checked.Ok(
            DeleteTarget(charIdentifier, hash, format.slot(charIdentifier) ?: 1, charName.first, charName.second, schemaColumns)
        )
    }

    /** First write, before backup and scan: the chosen vehicles go to the license's stash. */
    private fun stashVehicles(keepPlates: List<String>, target: DeleteTarget): List<String> {
        val stashed = mutableListOf<String>()
        for (plate in keepPlates.distinct()) {
            val count = vehicles.transfer(plate, from = target.identifier, to = target.stashOwner, park = true) ?: 0
            if (count > 0) {
                stashed.add(plate)
                logger.info("[CHAR-DELETE] Vehicle {} stashed ({})", LogRedaction.plate(plate), characterIds.masked(target.identifier))
            } else {
                logger.warn("[CHAR-DELETE] Vehicle {} does not belong to {} — not stashed", LogRedaction.plate(plate), characterIds.masked(target.identifier))
            }
        }
        return stashed
    }

    /** Plates still owned by the character after stashing; they get deleted. */
    private fun remainingPlates(charIdentifier: String): List<String> =
        vehicles.ownedBy(charIdentifier).orEmpty().map { it.plate }.filter { it.isNotBlank() }

    /**
     * Delete and backup scope without duplicates: the phone cascade, tables keyed by the character id,
     * `vehicle_parking` per plate (JSON `tuning[0]`) and every text column holding the id (runtime scan
     * plus `CHARACTER_ID` references of the mapping, minus those it keeps).
     */
    private fun deletePlan(target: DeleteTarget, phoneKeys: FiveMPhoneCascadeService.PhoneKeys, deletePlates: List<String>): List<SqlScope> {
        val plan = LinkedHashSet<SqlScope>()
        plan += phoneCascadeService.buildDeleteScopes(phoneKeys, target.schemaColumns)
        plan += phoneCascadeService.buildIdentifierScopes(target.identifier, target.schemaColumns)
        if (target.schemaColumns.containsKey("vehicle_parking")) {
            deletePlates.forEach { plan += SqlScope("vehicle_parking", "TRIM(JSON_UNQUOTE(JSON_EXTRACT(tuning, '$[0]'))) = TRIM(?)", listOf(it)) }
        }
        val keyColumns = CharacterKeyColumns.forDelete(
            fiveMMySQLService.getTextColumns(), gameSchemas.forPrimary().references(ReferenceKind.CHARACTER_ID),
        )
        for ((table, column) in keyColumns) {
            if (holdsValue(table, column, target.identifier)) plan += SqlScope(table, "`$column` = ?", listOf(target.identifier))
        }
        return plan.toList()
    }

    private fun holdsValue(table: String, column: String, value: String): Boolean = try {
        (fiveMMySQLService.onQueryPrepared("SELECT COUNT(*) AS cnt FROM `$table` WHERE `$column` = ?", value) { rs ->
            if (rs.next()) rs.getInt("cnt") else 0
        } ?: 0) > 0
    } catch (e: Exception) {
        logger.debug("[CHAR-DELETE] Scan skipped: $table.$column (${e.message})")
        false
    }

    /** Backup before the first DELETE: the abort point. */
    private fun writeBackup(target: DeleteTarget, plan: List<SqlScope>, stashedPlates: List<String>, fromUser: User): Path =
        sqlBackupService.write(
            plan,
            "slot${target.slot}_${target.licenseHash}_${sqlBackupService.sanitizeFileName(target.firstName)}_" +
                "${sqlBackupService.sanitizeFileName(target.lastName)}_backup",
            listOf(
                "Aktion: Charakter löschen",
                "Admin: ${fromUser.username}",
                "Charakter: ${target.fullName} (${target.identifier})",
                "Gestashte Fahrzeuge (NICHT gelöscht, owner='${target.stashOwner}'): " +
                    stashedPlates.ifEmpty { listOf("keine") }.joinToString(", "),
            ),
        )

    private class DeleteRun(val deletedRows: Int, val tables: Set<String>, val failedTables: List<String>)

    /** No transaction: an error is noted and it continues; the backup is the restore path. */
    private fun runDeletes(plan: List<SqlScope>): DeleteRun {
        var deletedRows = 0
        val tables = mutableSetOf<String>()
        val failedTables = mutableListOf<String>()
        for (action in plan) {
            val count = fiveMMySQLService.onUpdatePreparedCount(
                "DELETE FROM `${action.table}` WHERE ${action.whereSql}", *action.params.toTypedArray()
            )
            if (count < 0) {
                failedTables.add("${action.table} (${action.whereSql})")
                logger.error("[CHAR-DELETE] Error at ${action.table} WHERE ${action.whereSql}")
            } else if (count > 0) {
                deletedRows += count
                tables.add(action.table)
                logger.info("[CHAR-DELETE] ${action.table} WHERE ${action.whereSql} -> $count rows")
            }
        }
        return DeleteRun(deletedRows, tables, failedTables)
    }

    /** Without a panel user the note goes to the panel audit log (`GameDataAuditTrail`) and a hint is returned. */
    private fun saveNote(
        target: DeleteTarget,
        run: DeleteRun,
        stashedPlates: List<String>,
        backupFile: Path,
        affectedUser: User?,
        fromUser: User,
    ): UiMessage? {
        val noteText = """Charakter gelöscht: ${target.fullName} (${target.identifier})
Betroffene Tabellen: ${run.tables.size} | Datensätze: ${run.deletedRows}
Gestashte Fahrzeuge: ${stashedPlates.ifEmpty { listOf("keine") }.joinToString(", ")}
Backup: ${backupFile.fileName}
Fehlgeschlagene Tabellen: ${run.failedTables.ifEmpty { listOf("keine") }.joinToString(", ")}
Tabellen: ${run.tables.sorted().joinToString(", ")}"""
        if (affectedUser == null) {
            gameDataAudit.noteWithoutUser(target.identifier, noteText, fromUser)
            logger.info("[CHAR-DELETE] No panel user for {} — note kept in the panel audit log", characterIds.masked(target.identifier))
            return UiMessage("fivem.common.hint.no-user-note")
        }
        userNoteService.save(UserNote(affectedUser = affectedUser, fromUser = fromUser, note = noteText))
        return null
    }

    /**
     * Everything failed (e.g. missing DELETE grant) is an error. The message only names the number of
     * failed tables: the list is in log and note; in the message it would end up URL-encoded in the
     * redirect (too long header = bad gateway).
     */
    private fun result(
        target: DeleteTarget,
        run: DeleteRun,
        stashedPlates: List<String>,
        backupFile: Path,
        noteHint: UiMessage?,
    ): CharDeleteResult {
        val backupName = backupFile.fileName.toString()
        if (run.deletedRows == 0 && run.failedTables.isNotEmpty()) {
            return CharDeleteResult(
                success = false,
                message = UiMessage("fivem.char.delete.nothing-deleted", run.failedTables.size, run.failedTables.first().substringBefore(" (")),
                failedTables = run.failedTables,
                stashedPlates = stashedPlates,
                backupFileName = backupName,
            )
        }
        var message = UiMessage("fivem.char.delete.done", target.fullName, run.tables.size, run.deletedRows, platesText(stashedPlates), backupName)
        if (run.failedTables.isNotEmpty()) {
            message = UiMessage("fivem.common.with-hint", message, UiMessage("fivem.char.delete.failed-tables", run.failedTables.size))
        }
        noteHint?.let { message = UiMessage("fivem.common.with-hint", message, it) }
        return CharDeleteResult(
            success = true,
            message = message,
            deletedRows = run.deletedRows,
            tables = run.tables,
            failedTables = run.failedTables,
            stashedPlates = stashedPlates,
            backupFileName = backupName,
        )
    }

    private fun platesText(plates: List<String>): Any =
        if (plates.isEmpty()) UiMessage("fivem.char.delete.none") else plates.joinToString(", ")

}
