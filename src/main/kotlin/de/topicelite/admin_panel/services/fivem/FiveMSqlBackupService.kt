package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.utils.SafePath
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.nio.file.Files
import java.nio.file.Path
import java.time.format.DateTimeFormatter

/**
 * Ein Ausschnitt der Game-DB: `<table>` eingeschränkt durch `whereSql` (prepared, Werte in [params]).
 * Dient zugleich als Lösch-Einheit (`DELETE FROM <table> WHERE <whereSql>`) und als Backup-Umfang
 * (`SELECT * FROM <table> WHERE <whereSql>`) — beides muss denselben Zeilen entsprechen, sonst
 * sichert das Backup etwas anderes, als die Aktion anfasst.
 */
data class SqlScope(val table: String, val whereSql: String, val params: List<Any>)

/**
 * Schreibt betroffene Zeilen der FiveM-Game-DB als INSERT-Statements in eine SQL-Datei — die
 * Wiederherstellungs-Garantie für destruktive Aktionen (Charakter löschen, Handy entfernen,
 * Nummernwechsel ohne Datenmitnahme).
 *
 * Aus `FiveMCharacterDeleteService` herausgelöst, damit es nur **eine** Implementierung gibt.
 * Ablage: `<panel.data-dir>/char-backups` (`PanelDataDir.charBackups`).
 */
@Service
class FiveMSqlBackupService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val dataDir: PanelDataDir,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Schreibt für alle [scopes] die betroffenen Zeilen als INSERT-Statements.
     *
     * @param baseName Dateiname ohne Endung; existiert die Datei bereits, wird `_2`, `_3`, … angehängt.
     * @param headerLines Kommentarzeilen für den Dateikopf (ohne führendes `--`; CR/LF/NUL wird zu Leerzeichen).
     * @param strict `true` = eine fehlgeschlagene Abfrage (DB weg, Tabelle fehlt) bricht mit
     *   IOException ab, statt den Scope still leer zu sichern. Für Aktionen, die genau diese Zeilen
     *   danach ändern (Job löschen, Job umbenennen). Bestehende Aufrufer sichern bewusst auch über
     *   Tabellen hinweg, die nicht auf jedem Server existieren — für sie bleibt es `false`.
     * @throws java.io.IOException wenn die Datei nicht geschrieben werden kann — der Aufrufer MUSS
     *   das als Abbruchbedingung behandeln und darf davor nichts verändert haben.
     */
    fun write(scopes: List<SqlScope>, baseName: String, headerLines: List<String>, strict: Boolean = false): Path {
        val dir = dataDir.charBackups
        Files.createDirectories(dir)

        // baseName carries names from the game database and the request: never outside the backup folder.
        var file = SafePath.resolveInside(dir, "$baseName.sql")
        var suffix = 2
        while (Files.exists(file)) {
            file = SafePath.resolveInside(dir, "${baseName}_$suffix.sql")
            suffix++
        }

        val sb = StringBuilder()
        sb.append("-- Admin-Panel — Game-DB-Backup\n")
        sb.append("-- Datum: ${utcNow().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))}\n")
        // Zeilenumbruch im Kommentar wäre ausführbares SQL beim Restore (Kopfzeilen enthalten freie
        // Namen aus der Game-DB) — CR/LF (und NUL, beendet den Kommentar im Server-Lexer) deshalb
        // durch ein Leerzeichen ersetzen.
        headerLines.forEach { sb.append("-- ").append(it.replace(Regex("[\\r\\n\\x00]+"), " ")).append('\n') }
        sb.append('\n')
        // Die phone_*-Tabellen hängen per FK aneinander — ohne das würde die Restore-Reihenfolge scheitern
        sb.append("SET FOREIGN_KEY_CHECKS=0;\n\n")

        val writtenInserts = mutableSetOf<String>() // dedupliziert Zeilen, die mehrere Scopes treffen
        var rowCount = 0
        for (scope in scopes) {
            val inserts = fiveMMySQLService.onQueryPrepared(
                "SELECT * FROM `${scope.table}` WHERE ${scope.whereSql}", *scope.params.toTypedArray()
            ) { rs ->
                val meta = rs.metaData
                val colCount = meta.columnCount
                val colNames = (1..colCount).joinToString(", ") { "`${meta.getColumnName(it)}`" }
                buildList<String> {
                    while (rs.next()) {
                        val values = (1..colCount).joinToString(", ") { renderSqlValue(rs.getObject(it), rs.getString(it)) }
                        add("INSERT INTO `${scope.table}` ($colNames) VALUES ($values);")
                    }
                }
            } ?: if (strict) throw java.io.IOException("Backup-Abfrage auf `${scope.table}` fehlgeschlagen") else emptyList<String>()
            for (insert in inserts) {
                if (writtenInserts.add(insert)) {
                    sb.append(insert).append('\n')
                    rowCount++
                }
            }
        }
        sb.append("\nSET FOREIGN_KEY_CHECKS=1;\n")
        sb.append("-- Ende Backup ($rowCount Zeilen)\n")

        Files.writeString(file, sb.toString())
        // The file name carries the character key and name (the caller puts it into the note): not into the log.
        logger.info("[GAMEDB-BACKUP] written: {} rows, {} scopes", rowCount, scopes.size)
        return file
    }

    /** Rendert einen Spaltenwert als SQL-Literal für das Backup. */
    private fun renderSqlValue(obj: Any?, stringValue: String?): String {
        return when (obj) {
            null -> "NULL"
            is Boolean -> if (obj) "1" else "0"
            is Number -> obj.toString()
            is ByteArray -> "0x" + obj.joinToString("") { "%02x".format(it) }
            else -> {
                val s = (stringValue ?: obj.toString())
                    .replace("\u0000", "")
                    .replace("\\", "\\\\")
                    .replace("'", "\\'")
                "'$s'"
            }
        }
    }

    /** Macht aus freiem Text (Namen, Nummern) einen dateinamentauglichen Baustein. */
    fun sanitizeFileName(input: String): String =
        input.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "unbekannt" }
}
