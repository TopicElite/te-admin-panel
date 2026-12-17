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
 * A slice of the game database: `<table>` limited by `whereSql` (prepared, values in [params]).
 * Serves as delete unit (`DELETE FROM <table> WHERE <whereSql>`) and as backup scope
 * (`SELECT * FROM <table> WHERE <whereSql>`); both must match the same rows, otherwise the backup
 * saves something other than what the action touches.
 */
data class SqlScope(val table: String, val whereSql: String, val params: List<Any>)

/**
 * Writes affected game database rows as INSERT statements into an SQL file: the restore guarantee
 * for destructive actions (delete character, remove phone, number change without keeping data).
 *
 * Stored in `<panel.data-dir>/char-backups` (`PanelDataDir.charBackups`).
 */
@Service
class FiveMSqlBackupService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val dataDir: PanelDataDir,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * @param baseName file name without extension; if the file exists, `_2`, `_3`, … is appended.
     * @param headerLines comment lines for the file header (without leading `--`; CR/LF/NUL become spaces).
     * @param strict `true` = a failed query (database gone, table missing) aborts with IOException
     *   instead of silently backing up an empty scope. For actions that change exactly these rows
     *   afterwards. Callers whose scopes include tables not present on every server keep `false`.
     * @throws java.io.IOException if the file cannot be written; the caller MUST treat this as abort
     *   condition and must not have changed anything before.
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
        // A line break in the comment would be executable SQL on restore (header lines carry free
        // names from the game database); replace CR/LF (and NUL, which ends the comment in the
        // server lexer) with a space.
        headerLines.forEach { sb.append("-- ").append(it.replace(Regex("[\\r\\n\\x00]+"), " ")).append('\n') }
        sb.append('\n')
        // The phone_* tables reference each other via FK; without this the restore order would fail
        sb.append("SET FOREIGN_KEY_CHECKS=0;\n\n")

        val writtenInserts = mutableSetOf<String>() // dedupes rows hit by several scopes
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

    /** Turns free text (names, numbers) into a file-name-safe part. */
    fun sanitizeFileName(input: String): String =
        input.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "unbekannt" }
}
