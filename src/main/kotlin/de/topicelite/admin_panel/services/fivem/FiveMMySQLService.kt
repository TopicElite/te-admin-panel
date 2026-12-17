package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.SqlIdentifier
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.time.SystemTime
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.sql.Connection
import java.sql.ResultSet
import java.sql.SQLException
import java.time.LocalDateTime
import java.time.ZoneId
import javax.sql.DataSource

/**
 * The game database of the main server (`GameServer.primaryServer`). Most player, character and vehicle pages
 * read here; other servers are reached through [GameDatabases] directly.
 */
@Service
class FiveMMySQLService(
    private val primary: PrimaryServer,
    private val databases: GameDatabases,
    private val missingSchema: MissingSchemaLog,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    private fun getDataSource(): DataSource? = primary.get()?.let(databases::dataSource)

    /** Zone of the main server's game database (`GameServer.gameZone`). */
    fun zone(): ZoneId = primary.get()?.gameZone() ?: SystemTime.zone()

    /** A DATETIME value read here as UTC value of the panel. */
    fun utc(value: LocalDateTime?): LocalDateTime? = value?.let { SystemTime.fromZone(it, zone()) }

    /** A UTC value of the panel as DATETIME value for this database. */
    fun local(utc: LocalDateTime?): LocalDateTime? = utc?.let { SystemTime.toZone(it, zone()) }

    fun <T> onQueryPrepared(sql: String, vararg params: Any?, block: (ResultSet) -> T): T? {
        return try {
            getDataSource()?.connection?.use { conn ->
                conn.prepareStatement(sql).use { ps ->
                    params.forEachIndexed { i, param -> ps.setObject(i + 1, param) }
                    ps.executeQuery().use { rs -> block(rs) }
                }
            }
        } catch (e: SQLException) {
            logFailure("Prepared query failed", e)
            null
        }
    }

    fun <T> onQuery(sql: String, block: (ResultSet) -> T): T? {
        return try {
            getDataSource()?.connection?.use { conn ->
                conn.createStatement().use { stmt ->
                    stmt.executeQuery(sql).use { rs -> block(rs) }
                }
            }
        } catch (e: SQLException) {
            logFailure("Query failed", e)
            null
        }
    }

    /**
     * @return number of affected rows, -1 on an SQL error
     */
    fun onUpdatePreparedCount(sql: String, vararg params: Any?): Int {
        return try {
            getDataSource()?.connection?.use { conn ->
                conn.prepareStatement(sql).use { ps ->
                    params.forEachIndexed { i, param -> ps.setObject(i + 1, param) }
                    ps.executeUpdate()
                }
            } ?: -1
        } catch (e: SQLException) {
            logFailure("Prepared update (count) failed", e)
            -1
        }
    }

    /**
     * All text columns of the current schema as (TABLE_NAME, COLUMN_NAME), base of the generic license scan
     * and the character deletion. Only names that pass [usableNames].
     */
    fun getTextColumns(): List<Pair<String, String>> {
        return onQuery("""
            SELECT TABLE_NAME, COLUMN_NAME
            FROM information_schema.columns
            WHERE table_schema = DATABASE()
              AND DATA_TYPE IN ('varchar','char','text','mediumtext','longtext')
        """.trimIndent()) { rs ->
            val list = mutableListOf<Pair<String, String>>()
            while (rs.next()) {
                val table = rs.getString(1) ?: continue
                val column = rs.getString(2) ?: continue
                if (usableNames(table, column)) list.add(table to column)
            }
            list
        } ?: emptyList()
    }

    /**
     * Whether names from `information_schema` may go into SQL text: only what [SqlIdentifier] allows (no
     * backticks, dots, spaces). Others are logged and skipped instead of quoted.
     */
    fun usableNames(vararg names: String): Boolean =
        names.all(SqlIdentifier::isValid).also { ok ->
            if (!ok) logger.warn("Game DB: name skipped, not allowed as SQL identifier: {}", names.joinToString(".") { it.take(80) })
        }

    /**
     * Runs [block] on **one** connection in a real transaction: exception ⇒ rollback, else commit. For
     * all-or-nothing operations (phone number change); the other methods of this class take a pooled
     * autocommit connection per call and cannot be rolled back.
     *
     * ⚠️ **Do NOT disable `foreign_key_checks` here.** The phone tables hang almost entirely on
     * `phone_phones.phone_number` via `ON UPDATE CASCADE` / `ON DELETE CASCADE`. With
     * `foreign_key_checks = 0` InnoDB does **not** run these cascades, which the number change relies on.
     *
     * @return result of [block], or `null` on rollback / missing connection.
     */
    fun <T> inTransaction(block: (Connection) -> T): T? {
        val conn = try {
            getDataSource()?.connection
        } catch (e: SQLException) {
            logger.error("Transaction: connection failed: ${e.message}")
            null
        } ?: return null

        return conn.use { c ->
            val previousAutoCommit = c.autoCommit
            try {
                c.autoCommit = false
                val result = block(c)
                c.commit()
                result
            } catch (e: Exception) {
                try {
                    c.rollback()
                    logger.error("Transaction rolled back: ${e.message}")
                } catch (rollbackError: SQLException) {
                    logger.error("Transaction rollback FAILED: ${rollbackError.message} (original: ${e.message})")
                }
                null
            } finally {
                // Hikari returns the connection to the pool unchanged; without resetting, the next
                // borrower would run without autocommit.
                try {
                    c.autoCommit = previousAutoCommit
                } catch (e: SQLException) {
                    logger.error("Transaction: restoring autoCommit failed: ${e.message}")
                }
            }
        }
    }

    /** Prepared UPDATE/DELETE/INSERT on an **existing** connection (see [inTransaction]). */
    fun updateOn(conn: Connection, sql: String, vararg params: Any?): Int {
        return conn.prepareStatement(sql).use { ps ->
            params.forEachIndexed { i, param -> ps.setObject(i + 1, param) }
            ps.executeUpdate()
        }
    }

    /** Prepared SELECT on an **existing** connection (see [inTransaction]). */
    fun <T> queryOn(conn: Connection, sql: String, vararg params: Any?, block: (ResultSet) -> T): T {
        return conn.prepareStatement(sql).use { ps ->
            params.forEachIndexed { i, param -> ps.setObject(i + 1, param) }
            ps.executeQuery().use { rs -> block(rs) }
        }
    }

    fun onUpdatePrepared(sql: String, vararg params: Any?) {
        try {
            getDataSource()?.connection?.use { conn ->
                conn.prepareStatement(sql).use { ps ->
                    params.forEachIndexed { i, param -> ps.setObject(i + 1, param) }
                    ps.execute()
                }
            }
        } catch (e: SQLException) {
            logFailure("Prepared update failed", e)
        }
    }

    fun onUpdate(sql: String) {
        try {
            getDataSource()?.connection?.use { conn ->
                conn.createStatement().use { stmt -> stmt.execute(sql) }
            }
        } catch (e: SQLException) {
            logFailure("Update failed", e)
        }
    }

    /**
     * A missing table or column (script not installed) is a warning, once until a server or module changes
     * ([MissingSchemaLog]); every other database error stays an error on each occurrence.
     */
    private fun logFailure(what: String, e: SQLException) {
        when {
            !missingSchema.isMissingSchemaObject(e) -> logger.error("$what: ${e.message}")
            missingSchema.firstTime(e) -> logger.warn("$what: ${e.message} — the game database lacks this table or column " +
                "(is the script installed?). Reported once until a server or module changes.")
            else -> logger.debug("$what: ${e.message}")
        }
    }
}
