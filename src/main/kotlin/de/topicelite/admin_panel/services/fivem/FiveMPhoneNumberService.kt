package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.GamePhoneRepository
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneChangeResult
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.utils.LogRedaction
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.io.IOException
import java.nio.file.Path
import java.sql.Connection

/**
 * Changes a character's phone number or removes their phone completely.
 *
 * ## Why this is not "one UPDATE"
 * In LB-Phone the number is the foreign key across ~40 tables. What hangs on it and what the
 * database handles itself is described in [FiveMPhoneCascadeService].
 *
 * ## Order (critical)
 * 1. Validation: character offline AND player not online with another character
 * 2. Read the current state (exactly one phone per character)
 * 3. Choose the target number (input or generated) + **conflict check before any write**
 * 4. **SQL backup** (abort point: if it fails, nothing is changed)
 * 5. Transaction: `phone_phones` first (the FK cascade carries group A), then group B
 * 6. **Verification scan** inside the transaction; unexpected leftovers ⇒ rollback
 * 7. `UserNote` as audit entry
 *
 * Unlike the character deletion there is a real rollback here ([FiveMMySQLService.inTransaction]):
 * a half-moved phone would be worse than none.
 */
@Service
class FiveMPhoneNumberService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val phoneCascadeService: FiveMPhoneCascadeService,
    private val sqlBackupService: FiveMSqlBackupService,
    private val userNoteService: UserNoteService,
    private val characters: GameCharacterRepository,
    private val phones: GamePhoneRepository,
    private val gameSchemas: GameSchemaService,
    private val characterIds: CharacterIds,
    private val gameDataAudit: GameDataAuditTrail,
) {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val picker = PhoneNumberPicker(fiveMMySQLService)
    private val scan = PhoneNumberScan(fiveMMySQLService)

    private companion object {
        /** Shortest digit fragment the number search accepts. */
        const val MIN_SEARCH_DIGITS = 2

        /** The table of LB-Phone that every change here works on. */
        const val PHONE_TABLE = "phone_phones"
    }

    /**
     * Whether changing or removing a number is possible on the main server: only with LB-Phone (`phone_phones`).
     * Without it the number sits in the framework (QBCore/Qbox `charinfo.phone`) and the page offers no change.
     */
    fun available(): Boolean = gameSchemas.primaryHasTable(PHONE_TABLE)

    /** Shared preparation of both actions: validation + current state. */
    private data class PhoneContext(
        val charIdentifier: String,
        val firstName: String,
        val lastName: String,
        val fullName: String,
        val phoneRow: Map<String, Any?>,
        val oldNumber: String,
        val schema: Map<String, Set<String>>,
    )

    /** A number hit with its owner; the number itself has no page of its own. */
    data class PhoneNumberHit(
        val phoneNumber: String,
        val identifier: String,
        val fullName: String,
    )


    /**
     * Searches phone numbers by a digit fragment and returns their owners.
     *
     * Read-only and deliberately without the cascade: it searches only the phone table all foreign keys
     * hang on. A hit leads to the **character** detail page.
     */
    fun searchByNumber(fragment: String, limit: Int): List<PhoneNumberHit> {
        val digits = fragment.filter { it.isDigit() }
        if (digits.length < MIN_SEARCH_DIGITS) return emptyList()

        // Names in one follow-up query; only phones whose character exists.
        val found = phones.searchByNumber(digits, limit).orEmpty()
        val names = characters.findAll(found.mapNotNull { CharacterId.parse(it.owner) }).orEmpty()
            .associate { it.id.value to "${it.firstName} ${it.lastName}".trim() }
        return found.mapNotNull { phone ->
            names[phone.owner]?.let { PhoneNumberHit(phoneNumber = phone.number, identifier = phone.owner, fullName = it) }
        }
    }


    /**
     * @param requestedNumber desired number; blank/`null` ⇒ a free number in the existing format is generated.
     * @param keepData `true` = contacts, chats, social accounts etc. move along;
     *   `false` = the phone starts empty (everything is deleted, the backup is the only restore).
     */
    fun changeNumber(
        id: CharacterId,
        requestedNumber: String?,
        keepData: Boolean,
        affectedUser: User?,
        fromUser: User,
    ): PhoneChangeResult {
        val ctx = when (val loaded = loadContext(id, affectedUser)) {
            is ContextResult.Err -> return PhoneChangeResult(false, loaded.message)
            is ContextResult.Ok -> loaded.ctx
        }
        val newNumber = when (val target = picker.choose(requestedNumber)) {
            is PhoneNumberPicker.TargetNumber.Refused -> return PhoneChangeResult(false, target.message)
            is PhoneNumberPicker.TargetNumber.Chosen -> target.number
        }
        if (newNumber == ctx.oldNumber) {
            return PhoneChangeResult(false, UiMessage("fivem.phone-number.same", ctx.oldNumber))
        }
        // Before any write: a taken number would merge the FK cascades of two phones.
        if (picker.numberExists(newNumber)) {
            return PhoneChangeResult(false, UiMessage("fivem.phone-number.taken", newNumber))
        }

        val scopes = cascadeScopes(ctx)
        val modeLabel = if (keepData) "Daten wandern mit" else "Daten werden gelöscht"
        val backupFile = writeBackup(
            ctx, scopes,
            action = "Telefonnummer ändern (${ctx.oldNumber} → $newNumber, $modeLabel)",
            adminName = fromUser.username,
            fileSuffix = "change",
        ) ?: return PhoneChangeResult(false, UiMessage("fivem.common.backup-failed.changed"))
        val backupName = backupFile.fileName.toString()

        // Foreign contact/block lists remain only when keeping data; the deliberately skipped
        // columns (isScanIgnored) remain in both modes.
        val allowedLeftovers = if (keepData) foreignRefColumns(ctx.schema) else emptySet()
        val (affectedRows, tables) = fiveMMySQLService.inTransaction { conn ->
            val changes = Changes()
            if (keepData) moveNumber(conn, ctx, newNumber, changes) else recreateEmpty(conn, ctx, scopes, newNumber, changes)
            verifyGone(conn, ctx.oldNumber, "alte Nummer") { it in allowedLeftovers }
            changes.result()
        } ?: return PhoneChangeResult(
            false,
            UiMessage("fivem.phone-number.change-rolled-back", backupName),
            oldNumber = ctx.oldNumber,
            backupFileName = backupName,
        )

        // Full values (name, key, numbers, backup file) are in the note; the log line only masks them.
        logger.info(
            "[PHONE-CHANGE] {}: {} -> {} (keep data: {}) | {} rows in {} tables",
            characterIds.masked(ctx.charIdentifier), LogRedaction.phone(ctx.oldNumber), LogRedaction.phone(newNumber),
            keepData, affectedRows, tables.size,
        )

        val noteHint = saveNote(
            affectedUser, fromUser,
            """Telefonnummer geändert: ${ctx.fullName} (${ctx.charIdentifier})
Alt: ${ctx.oldNumber} | Neu: $newNumber | Modus: $modeLabel
Betroffene Tabellen: ${tables.size} | Datensätze: $affectedRows
Backup: ${backupFile.fileName}
Tabellen: ${tables.joinToString(", ")}""",
            logPrefix = "PHONE-CHANGE",
            charIdentifier = ctx.charIdentifier,
        )

        return PhoneChangeResult(
            success = true,
            message = withHint(
                UiMessage(
                    "fivem.phone-number.changed", ctx.oldNumber, newNumber,
                    UiMessage(if (keepData) "fivem.phone-number.mode.keep" else "fivem.phone-number.mode.delete"),
                    tables.size, affectedRows, backupName,
                ),
                noteHint,
            ),
            oldNumber = ctx.oldNumber,
            newNumber = newNumber,
            affectedRows = affectedRows,
            tables = tables,
            backupFileName = backupName,
        )
    }

    /** `phone_phones` first: the ON UPDATE CASCADE FKs carry group A along. */
    private fun moveNumber(conn: Connection, ctx: PhoneContext, newNumber: String, changes: Changes) {
        changes.add(
            "phone_phones",
            fiveMMySQLService.updateOn(conn, "UPDATE phone_phones SET phone_number = ? WHERE phone_number = ?", newNumber, ctx.oldNumber),
            always = true,
        )
        for (col in phoneCascadeService.updatableColumns(ctx.schema)) {
            changes.add(
                col.table,
                fiveMMySQLService.updateOn(conn, "UPDATE `${col.table}` SET `${col.column}` = ? WHERE `${col.column}` = ?", newNumber, ctx.oldNumber),
            )
        }
    }

    /**
     * Phone starts empty: delete the cascade and recreate the same `phone_phones` row with the new
     * number, so the character keeps a set-up device (PIN, name, settings).
     */
    private fun recreateEmpty(conn: Connection, ctx: PhoneContext, scopes: List<SqlScope>, newNumber: String, changes: Changes) {
        deleteScopes(conn, scopes, changes)
        changes.add("phone_phones", insertPhoneRow(conn, ctx.phoneRow, newNumber), always = true)
    }

    /**
     * Removes the phone completely (`phone_phones` row plus the whole cascade). The character then gets
     * a new one in game.
     *
     * @param confirmNumber must match the current number exactly (typed confirmation).
     */
    fun removePhone(
        id: CharacterId,
        confirmNumber: String,
        affectedUser: User?,
        fromUser: User,
    ): PhoneChangeResult {
        val ctx = when (val loaded = loadContext(id, affectedUser)) {
            is ContextResult.Err -> return PhoneChangeResult(false, loaded.message)
            is ContextResult.Ok -> loaded.ctx
        }

        if (confirmNumber.trim() != ctx.oldNumber) {
            return PhoneChangeResult(false, UiMessage("fivem.phone-number.confirm-mismatch", ctx.oldNumber))
        }

        val scopes = cascadeScopes(ctx)
        val backupFile = writeBackup(
            ctx, scopes,
            action = "Handy entfernen (Nummer ${ctx.oldNumber})",
            adminName = fromUser.username,
            fileSuffix = "remove",
        ) ?: return PhoneChangeResult(false, UiMessage("fivem.common.backup-failed.deleted"))
        val backupName = backupFile.fileName.toString()

        val (affectedRows, tables) = fiveMMySQLService.inTransaction { conn ->
            val changes = Changes()
            deleteScopes(conn, scopes, changes)
            verifyGone(conn, ctx.oldNumber, "Nummer") { false }
            changes.result()
        } ?: return PhoneChangeResult(
            false,
            UiMessage("fivem.phone-number.remove-rolled-back", backupName),
            oldNumber = ctx.oldNumber,
            backupFileName = backupName,
        )

        logger.info(
            "[PHONE-REMOVE] {}: phone {} removed | {} rows in {} tables",
            characterIds.masked(ctx.charIdentifier), LogRedaction.phone(ctx.oldNumber), affectedRows, tables.size,
        )

        val noteHint = saveNote(
            affectedUser, fromUser,
            """Handy entfernt: ${ctx.fullName} (${ctx.charIdentifier})
Nummer: ${ctx.oldNumber}
Betroffene Tabellen: ${tables.size} | Datensätze: $affectedRows
Backup: ${backupFile.fileName}
Tabellen: ${tables.joinToString(", ")}""",
            logPrefix = "PHONE-REMOVE",
            charIdentifier = ctx.charIdentifier,
        )

        return PhoneChangeResult(
            success = true,
            message = withHint(
                UiMessage("fivem.phone-number.removed", ctx.oldNumber, tables.size, affectedRows, backupName),
                noteHint,
            ),
            oldNumber = ctx.oldNumber,
            affectedRows = affectedRows,
            tables = tables,
            backupFileName = backupName,
        )
    }

    /** The cascade's delete units in an order that violates no foreign key. */
    private fun cascadeScopes(ctx: PhoneContext): List<SqlScope> {
        val keys = phoneCascadeService.collectKeys(listOf(ctx.oldNumber), ctx.schema)
        return phoneCascadeService.orderByBlockingFks(phoneCascadeService.buildDeleteScopes(keys, ctx.schema))
    }

    private fun deleteScopes(conn: Connection, scopes: List<SqlScope>, changes: Changes) {
        for (scope in scopes) {
            changes.add(
                scope.table,
                fiveMMySQLService.updateOn(conn, "DELETE FROM `${scope.table}` WHERE ${scope.whereSql}", *scope.params.toTypedArray()),
            )
        }
    }

    /**
     * Verification scan inside the transaction. An unexpected leftover throws and
     * [FiveMMySQLService.inTransaction] rolls back: better change nothing than leave an orphaned
     * reference (e.g. after a phone update with a new table).
     *
     * @param allowed locations that may remain (in addition to `isScanIgnored`)
     */
    private fun verifyGone(conn: Connection, number: String, what: String, allowed: (String) -> Boolean) {
        val leftovers = scan.columnsHolding(conn, number).filterNot { allowed(it) || phoneCascadeService.isScanIgnored(it) }
        if (leftovers.isNotEmpty()) {
            throw IllegalStateException(
                "Verifikation fehlgeschlagen — $what $number steht noch in: " + leftovers.sorted().joinToString(", ")
            )
        }
    }

    private class Changes {
        private var rows = 0
        private val tables = sortedSetOf<String>()

        /** @param always list the table even without changed rows (the phone itself) */
        fun add(table: String, changedRows: Int, always: Boolean = false) {
            rows += changedRows
            if (changedRows > 0 || always) tables.add(table)
        }

        fun result(): Pair<Int, Set<String>> = rows to tables.toSet()
    }

    /** Validation + current state. An error comes as a ready UI message. */
    private fun loadContext(id: CharacterId, affectedUser: User?): ContextResult {
        if (!available()) return ContextResult.Err(UiMessage("fivem.phone-number.no-lb-phone"))
        val charIdentifier = id.value
        val charName = characters.find(id)?.let { it.firstName to it.lastName }
            ?: return ContextResult.Err(UiMessage("fivem.common.char-not-found", charIdentifier))

        // Phone and framework keep data in memory and would overwrite the change on logout or
        // write in the middle of it.
        if (fiveMCharacterService.isCharOnline(id)) {
            return ContextResult.Err(UiMessage("fivem.common.offline-only.char"))
        }
        if (!affectedUser?.fiveMUser?.activeId.isNullOrBlank()) {
            return ContextResult.Err(UiMessage("fivem.common.offline-only.player"))
        }

        val schema = phoneCascadeService.getAllSchemaColumns()
        if (schema.isEmpty()) return ContextResult.Err(UiMessage("fivem.common.schema-failed"))

        val rows: List<Map<String, Any?>> = fiveMMySQLService.onQueryPrepared(
            "SELECT * FROM phone_phones WHERE owner_id = ?", charIdentifier
        ) { rs ->
            buildList {
                val meta = rs.metaData
                while (rs.next()) {
                    val row = LinkedHashMap<String, Any?>()
                    for (i in 1..meta.columnCount) row[meta.getColumnName(i)] = rs.getObject(i)
                    add(row)
                }
            }
        } ?: return ContextResult.Err(UiMessage("fivem.phone-number.read-failed"))

        if (rows.isEmpty()) {
            return ContextResult.Err(UiMessage("fivem.phone-number.none"))
        }
        // Expected is exactly one phone per owner_id; several are an unknown state, so abort
        // instead of silently taking the first.
        if (rows.size > 1) {
            return ContextResult.Err(UiMessage("fivem.phone-number.several", rows.size))
        }

        val phoneRow = rows.first()
        val oldNumber = phoneRow["phone_number"]?.toString()?.takeIf { it.isNotBlank() }
            ?: return ContextResult.Err(UiMessage("fivem.phone-number.no-number"))

        return ContextResult.Ok(
            PhoneContext(
                charIdentifier = charIdentifier,
                firstName = charName.first,
                lastName = charName.second,
                fullName = "${charName.first} ${charName.second}".trim(),
                phoneRow = phoneRow,
                oldNumber = oldNumber,
                schema = schema,
            )
        )
    }

    private fun writeBackup(
        ctx: PhoneContext,
        scopes: List<SqlScope>,
        action: String,
        adminName: String,
        fileSuffix: String,
    ): Path? {
        return try {
            val firstName = sqlBackupService.sanitizeFileName(ctx.firstName)
            val lastName = sqlBackupService.sanitizeFileName(ctx.lastName)
            sqlBackupService.write(
                scopes,
                "phone_${fileSuffix}_${sqlBackupService.sanitizeFileName(ctx.charIdentifier)}_${firstName}_${lastName}_backup",
                listOf(
                    "Aktion: $action",
                    "Admin: $adminName",
                    "Charakter: ${ctx.fullName} (${ctx.charIdentifier})",
                    "Bisherige Nummer: ${ctx.oldNumber}",
                ),
            )
        } catch (e: IOException) {
            logger.error("[PHONE] Backup failed — aborted BEFORE any change: ${e.message}")
            null
        }
    }

    private fun saveNote(
        affectedUser: User?,
        fromUser: User,
        noteText: String,
        logPrefix: String,
        charIdentifier: String,
    ): UiMessage? {
        if (affectedUser != null) {
            userNoteService.save(UserNote(affectedUser = affectedUser, fromUser = fromUser, note = noteText))
            return null
        }
        // Without a panel user the audit text must not get lost: it goes to the panel audit log, not the log
        gameDataAudit.noteWithoutUser(charIdentifier, noteText, fromUser)
        logger.info("[{}] No panel user for {} — note kept in the panel audit log", logPrefix, characterIds.masked(charIdentifier))
        return UiMessage("fivem.common.hint.no-user-note")
    }

    private fun withHint(text: UiMessage, hint: UiMessage?): UiMessage =
        hint?.let { UiMessage("fivem.common.with-hint", text, it) } ?: text


    /** Columns that deliberately remain on a change (foreign contact/block lists). */
    private fun foreignRefColumns(schema: Map<String, Set<String>>): Set<String> =
        phoneCascadeService.manualColumns(schema)
            .filter { it.ownership == FiveMPhoneCascadeService.Ownership.FOREIGN_REF }
            .map { "${it.table}.${it.column}" }
            .toSet()


    /** Recreates the `phone_phones` row with all old values but the new number. */
    private fun insertPhoneRow(conn: Connection, oldRow: Map<String, Any?>, newNumber: String): Int {
        val row = LinkedHashMap(oldRow)
        row["phone_number"] = newNumber
        val columns = row.keys.joinToString(", ") { "`$it`" }
        val placeholders = row.keys.joinToString(", ") { "?" }
        return fiveMMySQLService.updateOn(
            conn, "INSERT INTO phone_phones ($columns) VALUES ($placeholders)", *row.values.toTypedArray()
        )
    }

    private sealed interface ContextResult {
        data class Ok(val ctx: PhoneContext) : ContextResult
        data class Err(val message: UiMessage) : ContextResult
    }
}
