package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.SQLDialect
import org.jooq.Table
import org.jooq.conf.RenderQuotedNames
import org.jooq.conf.Settings
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionalEventListener
import java.sql.SQLException
import java.util.concurrent.ConcurrentHashMap
import javax.sql.DataSource

/**
 * jOOQ for the game database of a server. The dialect (MySQL or MariaDB) is read from the server once and kept
 * until the server changes; both speak almost the same SQL, the differences are JSON functions and a few
 * date functions, which jOOQ renders per dialect.
 */
@Component
class GameSql(private val databases: GameDatabases) {
    private val logger = LoggerFactory.getLogger(GameSql::class.java)
    private val dialects = ConcurrentHashMap<Long, SQLDialect>()

    init {
        System.setProperty("org.jooq.no-logo", "true")
        System.setProperty("org.jooq.no-tips", "true")
    }

    /** `null` when the server has no game database set up. */
    fun of(server: GameServer): DSLContext? {
        val dataSource = databases.dataSource(server) ?: return null
        val dialect = dialects[server.id] ?: detect(dataSource)?.also { d -> server.id?.let { dialects[it] = d } } ?: SQLDialect.MYSQL
        return context(dataSource, dialect)
    }

    @TransactionalEventListener(fallbackExecution = true)
    fun onServerChanged(event: GameServerChangedEvent) {
        dialects.remove(event.serverId)
    }

    private fun detect(dataSource: DataSource): SQLDialect? = try {
        dataSource.connection.use { dialectOf(it.metaData.databaseProductName, it.metaData.databaseProductVersion) }
    } catch (e: SQLException) {
        logger.warn("Game DB: dialect not detected: {}", e.message)
        null
    }

    companion object {
        /** MySQL Connector/J calls MariaDB "MySQL" as well; only the version string tells them apart. */
        fun dialectOf(productName: String?, productVersion: String?): SQLDialect =
            if (productName.orEmpty().contains("MariaDB", true) || productVersion.orEmpty().contains("MariaDB", true)) SQLDialect.MARIADB
            else SQLDialect.MYSQL

        fun context(dataSource: DataSource, dialect: SQLDialect): DSLContext =
            DSL.using(dataSource, dialect, Settings().withRenderQuotedNames(RenderQuotedNames.ALWAYS).withExecuteLogging(false))

        fun table(name: SqlIdentifier): Table<Record> = DSL.table(DSL.name(name.name))

        fun table(name: SqlIdentifier, alias: String): Table<Record> = table(name).`as`(alias)

        /**
         * The value of a resolved field as text, qualified with [alias] (default: its table). DATETIME and TIMESTAMP
         * come back as the wall clock of the game database; the caller converts them to UTC with the server's zone
         * (`GameServer.fromGameDb`, `FiveMMySQLService.utc`, `docs/configuration.md#time-zone`). A field in a JSON column reads the path with
         * `JSON_UNQUOTE(JSON_EXTRACT(column, ?))`: MySQL 5.7 and MariaDB both know these, `JSON_VALUE` not. The
         * path goes in as a bind parameter; a JSON `null` arrives as the text `null`.
         */
        fun text(field: ResolvedField, alias: String = field.table.name): Field<String> {
            val column = DSL.field(DSL.name(alias, field.column.name), String::class.java)
            val json = field.json ?: return column
            return DSL.field("json_unquote(json_extract({0}, {1}))", String::class.java, column, DSL.`val`(json.path))
        }

        /**
         * `left = right` across two tables. When the columns carry different collations (Qbox: `players` in
         * `utf8mb4_unicode_ci`, ox_inventory created later in the database default `utf8mb4_uca1400_ai_ci`), MariaDB
         * and MySQL refuse the comparison ("Illegal mix of collations"). Then [right] is converted to the character
         * set and collation of [left]; [left] stays as it is, so its index (the character key) still serves the join.
         * Same or unknown collations: a plain comparison.
         */
        fun same(schema: GameSchema, left: ResolvedField, leftAlias: String, right: ResolvedField, rightAlias: String): Condition {
            val l = text(left, leftAlias)
            val r = text(right, rightAlias)
            val target = schema.collationOf(left) ?: return l.eq(r)
            val source = schema.collationOf(right) ?: return l.eq(r)
            if (source.collation.equals(target.collation, ignoreCase = true)) return l.eq(r)
            return l.eq(DSL.field("convert({0} using ${target.charset}) collate ${target.collation}", String::class.java, r))
        }

        /** The bare column of [field] for UPDATE statements on a single table. */
        fun column(field: ResolvedField): Field<Any> = DSL.field(DSL.name(field.column.name), Any::class.java)

        /**
         * Assignments for an UPDATE of one row: a plain column gets the value, fields inside the same JSON column
         * are folded into one `JSON_SET(column, path1, ?, path2, ?)`.
         */
        fun assignments(values: Map<ResolvedField, Any?>): Map<Field<*>, Field<*>> =
            values.entries.groupBy { it.key.column }.map { (_, entries) ->
                val target = column(entries.first().key)
                val plain = entries.firstOrNull { it.key.json == null }
                val value: Field<*> = if (plain != null) {
                    DSL.`val`(plain.value)
                } else {
                    val parts = entries.flatMap { listOf(DSL.`val`(it.key.json!!.path), DSL.`val`(it.value)) }
                    val placeholders = parts.indices.joinToString("") { ", {${it + 1}}" }
                    DSL.field("json_set({0}$placeholders)", Any::class.java, target, *parts.toTypedArray())
                }
                target to value
            }.toMap()
    }
}
