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
 * Löscht einen FiveM-Charakter vollständig aus der Game-DB — inkl. der Telefon-Kaskade, die
 * [FiveMPhoneCascadeService] beschreibt. Vor dem ersten DELETE wird ein SQL-Backup aller betroffenen
 * Zeilen geschrieben ([FiveMSqlBackupService]). Kein Rollback möglich (autocommit, jede Action ein
 * eigenes Statement) — das Backup ist die einzige Wiederherstellungs-Garantie.
 *
 * Die Game-DB hat FK-Constraints (v.a. lb-phone/lbtablet): CASCADE-FKs regelt die DB beim
 * Parent-DELETE selbst; RESTRICT/NO-ACTION-FKs blockieren das Parent-DELETE, solange Child-Zeilen
 * existieren → die Actions werden per [FiveMPhoneCascadeService.orderByBlockingFks] child-vor-parent
 * sortiert.
 *
 * Echtgeld-Fahrzeuge werden vor der Löschung "gestasht": owner = "stash:<licenseHash>"
 * in der Fahrzeug-Tabelle der Zuordnung (`vehicle`) — und können später via [assignStashedVehicle] einem neuen Char
 * derselben Lizenz zugewiesen werden.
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
        // Nur ein Charakter derselben Lizenz: die Kennung muss die Lizenz im Format des Servers tragen
        val hash = characterIds.licenseHash(id) ?: return false
        val count = vehicles.transfer(plate, from = "stash:$hash", to = id.value) ?: 0
        if (count > 0) {
            logger.info("[CHAR-DELETE] Stashed vehicle {} assigned to {}", LogRedaction.plate(plate), characterIds.masked(id))
        }
        return count > 0
    }

    /**
     * Löscht den Charakter. Reihenfolge (kritisch): prüfen ohne
     * Schreibzugriff, Telefon-Schlüssel sammeln (vor jedem DELETE), Fahrzeuge aufbewahren, Lösch-Plan,
     * Backup als Abbruchpunkt, DELETEs (Fehler werden notiert, es geht weiter), Notiz.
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

    /** Was über den zu löschenden Charakter feststeht, bevor irgendetwas geschrieben wird. */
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
     * Prüfungen ohne Schreibzugriff. Fahrzeuge werden je Lizenz aufbewahrt: das geht nur, wenn die
     * Kennung die Lizenz trägt. Der Spieler darf auch mit keinem **anderen** Charakter online sein,
     * sonst schreiben LB-Phone/ESX während der Löschung Zeilen nach.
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

        // Alle Spalten aller Typen: fehlt eine Tabelle/Spalte der Kaskade (LB-Phone-Version), fällt die Regel weg.
        val schemaColumns = phoneCascadeService.getAllSchemaColumns()
        if (schemaColumns.isEmpty()) return refused(UiMessage("fivem.common.schema-failed"))
        return Checked.Ok(
            DeleteTarget(charIdentifier, hash, format.slot(charIdentifier) ?: 1, charName.first, charName.second, schemaColumns)
        )
    }

    /** Erster Schreibzugriff, vor Backup und Scan: die gewählten Fahrzeuge gehen an den Stash der Lizenz. */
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

    /** Kennzeichen, die nach dem Aufbewahren noch am Charakter hängen — sie werden gelöscht. */
    private fun remainingPlates(charIdentifier: String): List<String> =
        vehicles.ownedBy(charIdentifier).orEmpty().map { it.plate }.filter { it.isNotBlank() }

    /**
     * Lösch- und Backup-Umfang, ohne Doppelte: die Telefon-Kaskade, Tabellen am Charakter-Identifier,
     * `vehicle_parking` je Kennzeichen (im JSON `tuning[0]`) und jede Text-Spalte, die die Kennung trägt
     * (Laufzeit-Scan plus `CHARACTER_ID`-Verweise der Zuordnung, ohne die, die sie stehen lässt).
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

    /** Backup vor dem ersten DELETE — der Abbruchpunkt. */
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

    /** DELETEs ohne Transaktion: ein Fehler wird notiert, es geht weiter — das Backup ist die Wiederherstellung. */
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

    /** Notiz in der Akte; ohne Panel-User ins Protokoll des Panels (`GameDataAuditTrail`), dann mit Hinweis für die Meldung. */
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
     * Alles fehlgeschlagen (z. B. fehlendes DELETE-Recht) ist ein Fehler. Die Meldung nennt nur die
     * Zahl der fehlgeschlagenen Tabellen — die Liste steht in Log und Notiz, in der Meldung landete sie
     * URL-kodiert im Redirect (zu lange Header = Bad Gateway).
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

    /** Aufbewahrte Kennzeichen für die Meldung, „keine“ als eigener Text. */
    private fun platesText(plates: List<String>): Any =
        if (plates.isEmpty()) UiMessage("fivem.char.delete.none") else plates.joinToString(", ")

}
