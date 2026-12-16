package de.topicelite.admin_panel.gameserver

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionalEventListener
import java.sql.Connection
import java.sql.ResultSet
import java.sql.SQLException
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.sql.DataSource

/**
 * The game database of one server. Every call takes a connection from the pool of that server; errors are
 * logged and answered with `null`, like the rest of the game-database code expects. Times in the database are
 * wall clock of the server's [zone]; [utc]/[local] convert at the border, everything behind it is UTC.
 */
class GameDatabase(val server: GameServer, private val dataSource: DataSource) {
    private val logger = LoggerFactory.getLogger(GameDatabase::class.java)

    val label: String get() = server.name

    /** Zone of the wall clock in this database ([GameServer.gameZone]). */
    val zone: ZoneId get() = server.gameZone()

    /** A DATETIME value read here as UTC value of the panel (`docs/configuration.md#time-zone`). */
    fun utc(value: LocalDateTime?): LocalDateTime? = value?.let(server::fromGameDb)

    /** A UTC value of the panel as DATETIME value for this database. */
    fun local(utc: LocalDateTime?): LocalDateTime? = utc?.let(server::toGameDb)

    fun <T> query(sql: String, vararg params: Any?, block: (ResultSet) -> T): T? = try {
        dataSource.connection.use { conn -> conn.select(sql, *params, block = block) }
    } catch (e: SQLException) {
        logger.warn("Game DB {}: query failed: {}", server.key, e.message)
        null
    }

    /** Commit at the end, rollback on any exception. `null` = rolled back or no connection. */
    fun <T> inTransaction(block: (Connection) -> T): T? {
        val conn = try {
            dataSource.connection
        } catch (e: SQLException) {
            logger.warn("Game DB {}: no connection: {}", server.key, e.message)
            return null
        }
        return conn.use { c ->
            c.autoCommit = false
            try {
                block(c).also { c.commit() }
            } catch (e: Exception) {
                runCatching { c.rollback() }
                logger.warn("Game DB {}: transaction rolled back: {}", server.key, e.message)
                null
            } finally {
                runCatching { c.autoCommit = true }
            }
        }
    }
}

/** Prepared UPDATE/INSERT/DELETE on an open connection. */
fun Connection.update(sql: String, vararg params: Any?): Int =
    prepareStatement(sql).use { ps -> params.forEachIndexed { i, p -> ps.setObject(i + 1, p) }; ps.executeUpdate() }

/** Prepared SELECT on an open connection. */
fun <T> Connection.select(sql: String, vararg params: Any?, block: (ResultSet) -> T): T =
    prepareStatement(sql).use { ps -> params.forEachIndexed { i, p -> ps.setObject(i + 1, p) }; ps.executeQuery().use(block) }

/**
 * One connection pool per server with a game database, built on first use. A change of the server (or its
 * deletion) closes the pool; the next call builds a new one with the new values. A wrong password therefore
 * never holds up the start of the panel.
 */
@Component
class GameDatabases(private val connections: GameServerConnections) {
    private val logger = LoggerFactory.getLogger(GameDatabases::class.java)
    private val pools = ConcurrentHashMap<Long, HikariDataSource>()

    /** `null` when the server has no game database set up. */
    fun of(server: GameServer): GameDatabase? = dataSource(server)?.let { GameDatabase(server, it) }

    fun dataSource(server: GameServer): DataSource? {
        pools[server.id]?.takeIf { !it.isClosed }?.let { return it }
        val connection = connections.database(server) ?: return null
        return pools.compute(server.id!!) { _, current ->
            current?.takeIf { !it.isClosed } ?: open(server, connection)
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    fun onServerChanged(event: GameServerChangedEvent) {
        pools.remove(event.serverId)?.let {
            it.close()
            logger.info("Game DB pool of {} closed, rebuilt on the next access", event.serverKey)
        }
    }

    @PreDestroy
    fun closeAll() {
        pools.values.forEach(HikariDataSource::close)
        pools.clear()
    }

    private fun open(server: GameServer, connection: DatabaseConnection): HikariDataSource =
        HikariDataSource(HikariConfig().apply {
            poolName = "game-db-${server.key}"
            jdbcUrl = jdbcUrl(connection)
            username = connection.user
            password = connection.password
            maximumPoolSize = MAX_POOL_SIZE
            minimumIdle = 0
            connectionTimeout = CONNECTION_TIMEOUT_MS
            idleTimeout = IDLE_TIMEOUT_MS
            maxLifetime = MAX_LIFETIME_MS
            initializationFailTimeout = OPEN_WITHOUT_TEST_CONNECTION
        }).also { logger.info("Game DB pool for {} set up ({})", server.key, connection) }

    companion object {
        private const val MAX_POOL_SIZE = 5
        private const val CONNECTION_TIMEOUT_MS = 5_000L
        private const val IDLE_TIMEOUT_MS = 60_000L
        private const val MAX_LIFETIME_MS = 300_000L

        /** Hikari builds the pool without a test connection; an unreachable database fails the query, not the pool. */
        private const val OPEN_WITHOUT_TEST_CONNECTION = -1L

        /**
         * `serverTimezone=UTC` together with the JVM in UTC: the driver converts nothing, a DATETIME arrives as the
         * wall clock the game server wrote. Read it with `getObject(…, LocalDateTime)` (or as text) and convert it
         * with [GameDatabase.utc] / `GameServer.fromGameDb` — the zone of the game database is a setting of the
         * server (`game_db_time_zone`, `docs/configuration.md#time-zone`), not the driver's business.
         */
        fun jdbcUrl(connection: DatabaseConnection): String = connection.jdbcAddress +
            "?useUnicode=true&useJDBCCompliantTimezoneShift=true&useLegacyDatetimeCode=false&serverTimezone=UTC&autoReconnect=true"
    }
}
