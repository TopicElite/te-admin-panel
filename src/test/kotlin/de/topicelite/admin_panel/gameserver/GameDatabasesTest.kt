package de.topicelite.admin_panel.gameserver

import com.zaxxer.hikari.HikariDataSource
import de.topicelite.admin_panel.settings.SecretCipher
import de.topicelite.admin_panel.time.SystemTime
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Pools are built lazily and without a reachable database; a change of the server rebuilds them. */
class GameDatabasesTest {
    private val connections = GameServerConnections(SecretCipher.fromBase64(Base64.getEncoder().encodeToString(ByteArray(32) { 3 })))
    private val databases = GameDatabases(connections)
    private val server = GameServer(key = "live", name = "Live", databaseHost = "127.0.0.1", databasePort = 1, databaseName = "fivem", databaseUser = "panel", id = 1)

    @AfterTest
    fun close() = databases.closeAll()

    @Test
    fun `one pool per server, rebuilt after the server changed`() {
        val first = databases.dataSource(server)
        assertSame(first, databases.dataSource(server))
        databases.onServerChanged(GameServerChangedEvent(1, ServerKey("live"), deleted = false))
        assertTrue((first as HikariDataSource).isClosed)
        val second = databases.dataSource(server)
        assertNotSame(first, second)
        assertTrue(!(second as HikariDataSource).isClosed)
    }

    @Test
    fun `another server keeps its pool`() {
        val other = GameServer(key = "test", name = "Test", databaseHost = "127.0.0.1", databaseName = "fivem_test", databaseUser = "panel", id = 2)
        val pool = databases.dataSource(other)
        databases.onServerChanged(GameServerChangedEvent(1, ServerKey("live"), deleted = true))
        assertSame(pool, databases.dataSource(other))
    }

    @Test
    fun `no pool without a database, and an unreachable one answers null`() {
        assertNull(databases.of(GameServer(key = "none", id = 3)))
        assertNull(databases.of(server)!!.query("SELECT 1") { it.next() })
    }

    @Test
    fun `times of a game database are converted with its own zone, else with the system time zone`() {
        val summer = LocalDateTime.of(2026, 7, 1, 12, 0)
        val berlin = GameServer(key = "b", gameDbTimeZone = "Europe/Berlin", id = 4)
        assertEquals(LocalDateTime.of(2026, 7, 1, 10, 0), berlin.fromGameDb(summer))
        assertEquals(summer, berlin.toGameDb(berlin.fromGameDb(summer)))

        val unset = GameServer(key = "u", id = 5)
        try {
            SystemTime.use(ZoneId.of("America/New_York"))
            assertEquals(ZoneId.of("America/New_York"), unset.gameZone())
            assertEquals(LocalDateTime.of(2026, 7, 1, 16, 0), unset.fromGameDb(summer))
        } finally {
            SystemTime.use(SystemTime.UTC)
        }
        assertEquals(summer, unset.fromGameDb(summer))
    }

    @Test
    fun `the JDBC URL reads times as UTC and brackets IPv6 hosts`() {
        val url = GameDatabases.jdbcUrl(DatabaseConnection("::1", 3306, "fivem", "u", "p"))
        assertTrue(url.startsWith("jdbc:mysql://[::1]:3306/fivem?"))
        assertTrue(url.contains("serverTimezone=UTC"))
        assertEquals(false, DatabaseConnection("db", 3306, "fivem", "u", "secret").toString().contains("secret"))
    }
}
