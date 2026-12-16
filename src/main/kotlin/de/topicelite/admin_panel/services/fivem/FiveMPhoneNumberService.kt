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
 * Ändert die Telefonnummer eines Charakters oder entfernt sein Handy vollständig.
 *
 * ## Warum das nicht „ein UPDATE" ist
 * Die Nummer ist in LB-Phone der Fremdschlüssel über ~40 Tabellen. Was daran hängt und was davon
 * die DB selbst erledigt, beschreibt [FiveMPhoneCascadeService] — **dort** steht die Kaskade, nicht
 * hier.
 *
 * ## Reihenfolge (kritisch)
 * 1. Validierung — Char offline UND Spieler mit keinem anderen Char online
 * 2. Ist-Zustand lesen (genau ein Handy je Charakter)
 * 3. Zielnummer bestimmen (Eingabe oder generiert) + **Konflikt-Check vor jedem Schreibzugriff**
 * 4. **SQL-Backup** (Abbruchpunkt — schlägt es fehl, wird nichts verändert)
 * 5. Transaktion: `phone_phones` zuerst (die FK-Kaskade zieht Gruppe A nach), dann Gruppe B
 * 6. **Verifikations-Scan** noch in der Transaktion; unerwartete Resttreffer ⇒ Rollback
 * 7. `UserNote` als Audit-Eintrag
 *
 * Anders als beim Charakter-Löschen gibt es hier ein echtes Rollback
 * ([FiveMMySQLService.inTransaction]) — ein halb umgezogenes Handy wäre schlimmer als gar keines.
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
        /** Kürzestes Ziffernfragment, nach dem die Nummernsuche sucht. */
        const val MIN_SEARCH_DIGITS = 2

        /** The table of LB-Phone that every change here works on. */
        const val PHONE_TABLE = "phone_phones"
    }

    /**
     * Whether changing or removing a number is possible on the main server: only with LB-Phone (`phone_phones`).
     * Without it the number sits in the framework (QBCore/Qbox `charinfo.phone`) and the page offers no change.
     */
    fun available(): Boolean = gameSchemas.primaryHasTable(PHONE_TABLE)

    /** Gemeinsamer Vorlauf beider Aktionen: Validierung + Ist-Zustand. */
    private data class PhoneContext(
        val charIdentifier: String,
        val firstName: String,
        val lastName: String,
        val fullName: String,
        val phoneRow: Map<String, Any?>,
        val oldNumber: String,
        val schema: Map<String, Set<String>>,
    )

    /** Ein Nummern-Treffer samt Besitzer — die Nummer selbst hat keine eigene Seite. */
    data class PhoneNumberHit(
        val phoneNumber: String,
        val identifier: String,
        val fullName: String,
    )


    /**
     * Sucht Handynummern nach einem Ziffernfragment und liefert den Besitzer dazu (über die Schema-Zuordnung).
     *
     * Rein lesend und bewusst ohne die Kaskade aus [FiveMPhoneCascadeService]: gesucht wird nur in
     * `phone_phones`, der einen Tabelle, an der alle Fremdschlüssel hängen. Ein Treffer führt auf
     * die **Charakter**-Detailseite — eine Seite je Telefonnummer gibt es nicht.
     */
    fun searchByNumber(fragment: String, limit: Int): List<PhoneNumberHit> {
        val digits = fragment.filter { it.isDigit() }
        if (digits.length < MIN_SEARCH_DIGITS) return emptyList()

        // Nummer und Besitzer aus der Schema-Zuordnung (Entität `phone`), Namen in einer Folgeabfrage;
        // wie vorher nur Handys, deren Charakter es gibt.
        val found = phones.searchByNumber(digits, limit).orEmpty()
        val names = characters.findAll(found.mapNotNull { CharacterId.parse(it.owner) }).orEmpty()
            .associate { it.id.value to "${it.firstName} ${it.lastName}".trim() }
        return found.mapNotNull { phone ->
            names[phone.owner]?.let { PhoneNumberHit(phoneNumber = phone.number, identifier = phone.owner, fullName = it) }
        }
    }


    /**
     * Setzt eine neue Telefonnummer.
     *
     * @param requestedNumber Wunschnummer; leer/`null` ⇒ es wird eine freie Nummer im Format des
     *   Bestands erzeugt.
     * @param keepData `true` = Kontakte, Chats, Social-Accounts usw. wandern mit;
     *   `false` = das Handy startet leer (alles Bisherige wird gelöscht, das Backup ist die
     *   einzige Wiederherstellung).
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
        // Vor jedem Schreibzugriff: eine vergebene Nummer würde die FK-Kaskade zweier Handys verschmelzen.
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

        // Fremde Kontakt-/Blockierlisten bleiben nur beim Wechsel stehen; die bewusst
        // ausgelassenen Spalten (lbtablet_*, users.phone_number, …) in beiden Modi.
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

    /** Daten wandern mit: `phone_phones` zuerst — die ON-UPDATE-CASCADE-FKs ziehen Gruppe A von selbst nach. */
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
     * Handy startet leer: die Kaskade löschen und dieselbe `phone_phones`-Zeile mit neuer Nummer
     * anlegen — der Charakter behält ein eingerichtetes Gerät (PIN, Name, Einstellungen).
     */
    private fun recreateEmpty(conn: Connection, ctx: PhoneContext, scopes: List<SqlScope>, newNumber: String, changes: Changes) {
        deleteScopes(conn, scopes, changes)
        changes.add("phone_phones", insertPhoneRow(conn, ctx.phoneRow, newNumber), always = true)
    }

    /**
     * Entfernt das Handy vollständig: `phone_phones`-Zeile plus die gesamte Kaskade. Der Charakter
     * hat danach kein registriertes Handy und bekommt ingame ein neues.
     *
     * @param confirmNumber muss exakt der aktuellen Nummer entsprechen (Tipp-Bestätigung).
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

    /** Die Lösch-Einheiten der Kaskade in einer Reihenfolge, die keinen Fremdschlüssel verletzt. */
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
     * Verifikations-Scan noch in der Transaktion. Ein unerwarteter Rest wirft, und
     * [FiveMMySQLService.inTransaction] rollt zurück — lieber gar nichts ändern als eine verwaiste
     * Referenz hinterlassen (z. B. nach einem LB-Phone-Update mit neuer Tabelle).
     *
     * @param allowed Fundstellen, die stehen bleiben dürfen (zusätzlich zu `isScanIgnored`)
     */
    private fun verifyGone(conn: Connection, number: String, what: String, allowed: (String) -> Boolean) {
        val leftovers = scan.columnsHolding(conn, number).filterNot { allowed(it) || phoneCascadeService.isScanIgnored(it) }
        if (leftovers.isNotEmpty()) {
            throw IllegalStateException(
                "Verifikation fehlgeschlagen — $what $number steht noch in: " + leftovers.sorted().joinToString(", ")
            )
        }
    }

    /** Zählt geänderte Zeilen und die Tabellen, in denen sich etwas tat. */
    private class Changes {
        private var rows = 0
        private val tables = sortedSetOf<String>()

        /** @param always Tabelle auch ohne geänderte Zeile nennen (das Handy selbst) */
        fun add(table: String, changedRows: Int, always: Boolean = false) {
            rows += changedRows
            if (changedRows > 0 || always) tables.add(table)
        }

        fun result(): Pair<Int, Set<String>> = rows to tables.toSet()
    }

    /** Validierung + Ist-Zustand. Ein Fehler kommt als fertige Meldung für die UI. */
    private fun loadContext(id: CharacterId, affectedUser: User?): ContextResult {
        if (!available()) return ContextResult.Err(UiMessage("fivem.phone-number.no-lb-phone"))
        val charIdentifier = id.value
        val charName = characters.find(id)?.let { it.firstName to it.lastName }
            ?: return ContextResult.Err(UiMessage("fivem.common.char-not-found", charIdentifier))

        // Online-Sperre wie beim Charakter-Löschen: LB-Phone/ESX halten Daten im Speicher und
        // würden eine Änderung beim Ausloggen überschreiben oder mittendrin nachschreiben.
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
        // Auf Dev/Prod gilt: genau ein Handy je owner_id. Mehrere wären ein unbekannter Zustand —
        // dann lieber abbrechen als stillschweigend das erste zu nehmen.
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
        // Ohne Panel-User darf der Audit-Text nicht verloren gehen: er geht ins Protokoll des Panels, nicht ins Log
        gameDataAudit.noteWithoutUser(charIdentifier, noteText, fromUser)
        logger.info("[{}] No panel user for {} — note kept in the panel audit log", logPrefix, characterIds.masked(charIdentifier))
        return UiMessage("fivem.common.hint.no-user-note")
    }

    /** Erfolgsmeldung plus optionaler Hinweis (kein Panel-User → keine Notiz). */
    private fun withHint(text: UiMessage, hint: UiMessage?): UiMessage =
        hint?.let { UiMessage("fivem.common.with-hint", text, it) } ?: text


    /** Spalten, die beim Wechsel bewusst stehenbleiben (fremde Kontakt-/Blockierlisten). */
    private fun foreignRefColumns(schema: Map<String, Set<String>>): Set<String> =
        phoneCascadeService.manualColumns(schema)
            .filter { it.ownership == FiveMPhoneCascadeService.Ownership.FOREIGN_REF }
            .map { "${it.table}.${it.column}" }
            .toSet()


    /** Legt die `phone_phones`-Zeile mit allen Alt-Werten, aber neuer Nummer wieder an. */
    private fun insertPhoneRow(conn: Connection, oldRow: Map<String, Any?>, newNumber: String): Int {
        val row = LinkedHashMap(oldRow)
        row["phone_number"] = newNumber
        val columns = row.keys.joinToString(", ") { "`$it`" }
        val placeholders = row.keys.joinToString(", ") { "?" }
        return fiveMMySQLService.updateOn(
            conn, "INSERT INTO phone_phones ($columns) VALUES ($placeholders)", *row.values.toTypedArray()
        )
    }

    /** Ergebnis des Vorlaufs: entweder der Kontext oder eine fertige Fehlermeldung für die UI. */
    private sealed interface ContextResult {
        data class Ok(val ctx: PhoneContext) : ContextResult
        data class Err(val message: UiMessage) : ContextResult
    }
}
