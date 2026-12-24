package de.topicelite.admin_panel.services.update

import org.jooq.SQLDialect
import org.jooq.conf.RenderQuotedNames
import org.jooq.conf.Settings
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Types
import java.util.zip.GZIPOutputStream
import javax.sql.DataSource

/** What a backup wrote: the file, its tables and rows. */
data class PanelBackupResult(val file: Path, val tables: Int, val rows: Long)

/**
 * Dump of the panel database before a panel update, in Java so it works the same against MariaDB, MySQL and
 * PostgreSQL, on Linux and Windows, without `mariadb-dump` or `pg_dump` installed. Rows only: the schema of the old
 * version comes from starting the old JAR once on an empty database, then this file goes in (it empties every table
 * first, also the rows that start wrote).
 *
 * Tables come in the order of their foreign keys, so the inserts work on PostgreSQL without switching checks off.
 */
@Component
class PanelDatabaseBackup(private val dataSource: DataSource) {
    private val logger = LoggerFactory.getLogger(PanelDatabaseBackup::class.java)

    fun write(target: Path): PanelBackupResult {
        Files.createDirectories(target.parent)
        val part = target.resolveSibling("${target.fileName}.part")
        var tables = 0
        var rows = 0L
        dataSource.connection.use { connection ->
            connection.isReadOnly = true
            val dialect = dialectOf(connection)
            val ordered = tablesInOrder(connection)
            val ctx = DSL.using(dialect, Settings().withRenderQuotedNames(RenderQuotedNames.ALWAYS))
            GZIPOutputStream(Files.newOutputStream(part)).use { gzip ->
                BufferedWriter(OutputStreamWriter(gzip, StandardCharsets.UTF_8)).use { out ->
                    out.write("-- TE Admin Panel database backup (${dialect.name}), rows only.\n")
                    if (dialect != SQLDialect.POSTGRES) out.write("SET FOREIGN_KEY_CHECKS=0;\n")
                    ordered.asReversed().forEach { out.write("DELETE FROM ${ctx.render(DSL.name(it))};\n") }
                    ordered.forEach { table ->
                        rows += dumpTable(connection, ctx, table, out)
                        tables++
                    }
                    if (dialect == SQLDialect.POSTGRES) ordered.forEach { table -> resetIdentity(connection, table, out) }
                    if (dialect != SQLDialect.POSTGRES) out.write("SET FOREIGN_KEY_CHECKS=1;\n")
                }
            }
        }
        restrict(part)
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        logger.info("Panel database backup: {} tables, {} rows in {}", tables, rows, target)
        return PanelBackupResult(target, tables, rows)
    }

    /** Rows of the Liquibase history: the start after an update compares against this number. */
    fun changesets(): Int = dataSource.connection.use { countChangesets(it) }

    private fun dumpTable(connection: Connection, ctx: org.jooq.DSLContext, table: String, out: BufferedWriter): Long {
        var count = 0L
        connection.createStatement().use { statement ->
            statement.fetchSize = FETCH
            statement.executeQuery("SELECT * FROM ${ctx.render(DSL.name(table))}").use { rs ->
                val meta = rs.metaData
                val columns = (1..meta.columnCount).map { meta.getColumnName(it) }
                val head = "INSERT INTO ${ctx.render(DSL.name(table))} (${columns.joinToString(", ") { ctx.render(DSL.name(it)) }}) VALUES "
                while (rs.next()) {
                    val values = (1..meta.columnCount).joinToString(", ") { i -> ctx.render(DSL.inline(value(rs, i, meta.getColumnType(i)))) }
                    out.write(head)
                    out.write("($values);\n")
                    count++
                }
            }
        }
        return count
    }

    /** Types jOOQ renders as literals of every dialect; anything else (JSON, UUID, enums of PostgreSQL) as text. */
    private fun value(rs: ResultSet, index: Int, type: Int): Any? = when (type) {
        Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY, Types.BLOB -> rs.getBytes(index)
        Types.BIT, Types.BOOLEAN -> rs.getObject(index)?.let { rs.getBoolean(index) }
        Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT -> rs.getObject(index)?.let { rs.getLong(index) }
        Types.DECIMAL, Types.NUMERIC -> rs.getBigDecimal(index)
        Types.REAL, Types.FLOAT, Types.DOUBLE -> rs.getObject(index)?.let { rs.getDouble(index) }
        Types.DATE -> rs.getDate(index)
        Types.TIME -> rs.getTime(index)
        Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> rs.getTimestamp(index)
        else -> rs.getString(index)
    }

    /** PostgreSQL keeps the next id in a sequence that the inserts with explicit ids do not move. */
    private fun resetIdentity(connection: Connection, table: String, out: BufferedWriter) {
        // Only generated integer ids: a text column named id has no sequence, and PostgreSQL type-checks the whole
        // statement before any row could skip it.
        val generated = connection.metaData.getColumns(null, connection.schema, table, "id").use { rs ->
            rs.next() && rs.getInt("DATA_TYPE") in INTEGER_TYPES &&
                (rs.getString("IS_AUTOINCREMENT") == "YES" || rs.getString("COLUMN_DEF").orEmpty().startsWith("nextval("))
        }
        if (!generated) return
        val quoted = "\"" + table.replace("\"", "\"\"") + "\""
        out.write("SELECT setval(pg_get_serial_sequence('${quoted.replace("'", "''")}', 'id'), COALESCE((SELECT MAX(\"id\") FROM $quoted), 0) + 1, false) WHERE pg_get_serial_sequence('${quoted.replace("'", "''")}', 'id') IS NOT NULL;\n")
    }

    /** Tables of the panel's schema, parents before children; the lock table of Liquibase stays out. */
    private fun tablesInOrder(connection: Connection): List<String> {
        val meta = connection.metaData
        val catalog = connection.catalog
        val schema = connection.schema
        val names = meta.getTables(catalog, schema, "%", arrayOf("TABLE")).use { rs ->
            buildList { while (rs.next()) add(rs.getString("TABLE_NAME")) }
        }.filterNot { it.equals("DATABASECHANGELOGLOCK", ignoreCase = true) }.sorted()
        val parents = names.associateWith { table ->
            meta.getImportedKeys(catalog, schema, table).use { rs ->
                buildSet { while (rs.next()) rs.getString("PKTABLE_NAME")?.takeIf { it != table && it in names }?.let(::add) }
            }
        }
        val done = linkedSetOf<String>()
        fun visit(table: String, path: Set<String>) {
            if (table in done || table in path) return
            parents.getValue(table).forEach { visit(it, path + table) }
            done += table
        }
        names.forEach { visit(it, emptySet()) }
        return done.toList()
    }

    private fun restrict(file: Path) {
        runCatching { Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------")) }
    }

    companion object {
        private const val FETCH = 500
        private val INTEGER_TYPES = setOf(Types.SMALLINT, Types.INTEGER, Types.BIGINT)

        fun dialectOf(connection: Connection): SQLDialect {
            val product = connection.metaData.databaseProductName.orEmpty()
            return when {
                product.contains("PostgreSQL", ignoreCase = true) -> SQLDialect.POSTGRES
                product.contains("MariaDB", ignoreCase = true) || connection.metaData.databaseProductVersion.orEmpty().contains("MariaDB", ignoreCase = true) -> SQLDialect.MARIADB
                else -> SQLDialect.MYSQL
            }
        }

        /** Unquoted on purpose: Liquibase names it in upper case on MySQL and MariaDB, PostgreSQL folds to lower case. */
        fun countChangesets(connection: Connection): Int =
            connection.createStatement().use { s -> s.executeQuery("SELECT COUNT(*) FROM DATABASECHANGELOG").use { rs -> rs.next(); rs.getInt(1) } }
    }
}
