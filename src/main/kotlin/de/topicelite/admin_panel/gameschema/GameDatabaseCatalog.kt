package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.sql.SQLException
import javax.sql.DataSource

/**
 * One column as `information_schema` describes it. Names keep the case the database reports. [charset] and
 * [collation] only for text columns (`null` otherwise).
 */
data class CatalogColumn(
    val table: String,
    val column: String,
    val dataType: String,
    val maxLength: Long?,
    val charset: String? = null,
    val collation: String? = null,
)

/** Character set and collation of a text column, for comparisons across tables ([GameSql.same]). */
data class ColumnCollation(val charset: String, val collation: String)

/**
 * The tables and columns of a game database. Table names compare case-insensitively: MySQL on Windows folds them,
 * on Linux it does not, and the panel cannot know which one a server runs on.
 */
class GameDatabaseCatalog(columns: List<CatalogColumn>) {
    private val byTable: Map<String, List<CatalogColumn>> = columns.groupBy { it.table.lowercase() }

    val tables: Set<String> get() = byTable.values.map { it.first().table }.toSet()

    fun hasTable(table: String): Boolean = byTable.containsKey(table.lowercase())

    fun columns(table: String): List<CatalogColumn> = byTable[table.lowercase()].orEmpty()

    fun column(table: String, column: String): CatalogColumn? = columns(table).firstOrNull { it.column.equals(column, true) }

    /** `table` or `table.column`, as in a profile's `detect` list. */
    fun has(entry: String): Boolean {
        val table = entry.substringBefore('.')
        val column = entry.substringAfter('.', "")
        return if (column.isEmpty()) hasTable(table) else column(table, column) != null
    }

    val allColumns: List<CatalogColumn> get() = byTable.values.flatten()

    /**
     * Collation of every text column, keyed `table.column` in lower case. Names that are not plain words
     * (`[A-Za-z0-9_]`) are left out: they would go into SQL as keywords.
     */
    fun collations(): Map<String, ColumnCollation> = allColumns.mapNotNull { c ->
        val charset = c.charset?.takeIf(SQL_WORD::matches) ?: return@mapNotNull null
        val collation = c.collation?.takeIf(SQL_WORD::matches) ?: return@mapNotNull null
        "${c.table.lowercase()}.${c.column.lowercase()}" to ColumnCollation(charset, collation)
    }.toMap()

    companion object {
        val EMPTY = GameDatabaseCatalog(emptyList())
        private val SQL_WORD = Regex("^[A-Za-z0-9_]{1,64}$")
    }
}

@Component
class GameDatabaseCatalogReader(private val databases: GameDatabases) {
    private val logger = LoggerFactory.getLogger(GameDatabaseCatalogReader::class.java)

    /** `null` when the server has no game database or it cannot be reached. */
    fun read(server: GameServer): GameDatabaseCatalog? {
        val dataSource = databases.dataSource(server) ?: return null
        return try {
            fromDataSource(dataSource)
        } catch (e: SQLException) {
            logger.warn("Game DB {}: tables not readable: {}", server.key, e.message)
            null
        }
    }

    companion object {
        fun fromDataSource(dataSource: DataSource): GameDatabaseCatalog = dataSource.connection.use { conn ->
            conn.prepareStatement(
                """
                SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, CHARACTER_SET_NAME, COLLATION_NAME
                FROM information_schema.columns
                WHERE table_schema = DATABASE()
                """.trimIndent()
            ).use { ps ->
                ps.executeQuery().use { rs ->
                    val columns = buildList {
                        while (rs.next()) {
                            add(
                                CatalogColumn(
                                    table = rs.getString(1),
                                    column = rs.getString(2),
                                    dataType = rs.getString(3).lowercase(),
                                    maxLength = rs.getLong(4).takeUnless { rs.wasNull() },
                                    charset = rs.getString(5),
                                    collation = rs.getString(6),
                                )
                            )
                        }
                    }
                    GameDatabaseCatalog(columns)
                }
            }
        }
    }
}
