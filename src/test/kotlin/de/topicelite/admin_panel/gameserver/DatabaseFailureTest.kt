package de.topicelite.admin_panel.gameserver

import org.junit.jupiter.api.Test
import java.net.ConnectException
import java.sql.SQLException
import java.sql.SQLInvalidAuthorizationSpecException
import java.sql.SQLNonTransientConnectionException
import java.sql.SQLSyntaxErrorException
import kotlin.test.assertEquals

/** The game database check says what went wrong in the operator's words, not the driver's (NAM-007). */
class DatabaseFailureTest {

    private val database = DatabaseConnection("db.example", 3307, "fivem", "panel", "secret")

    private fun key(e: SQLException) = DatabaseFailure.explain(e, database).key

    @Test
    fun `wrong user or password`() {
        val message = DatabaseFailure.explain(SQLInvalidAuthorizationSpecException("Access denied for user 'panel'@'10.0.0.2'", "28000", 1045), database)
        assertEquals("server.check.database.denied", message.key)
        assertEquals(listOf<Any?>("panel", "db.example:3307"), message.args)
    }

    @Test
    fun `unknown database and missing rights`() {
        assertEquals("server.check.database.unknown", key(SQLSyntaxErrorException("Unknown database 'fivem'", "42000", 1049)))
        assertEquals("server.check.database.no-rights", key(SQLSyntaxErrorException("Access denied for user to database 'fivem'", "42000", 1044)))
    }

    @Test
    fun `server not reachable`() {
        assertEquals("server.check.database.unreachable", key(SQLNonTransientConnectionException("Socket fail to connect", "08000")))
        assertEquals("server.check.database.unreachable", key(SQLException("Communications link failure", null, 0, ConnectException("Connection refused"))))
    }

    @Test
    fun `the cause decides when the outer exception carries no code`() {
        val wrapped = SQLException("Could not connect", null, 0, SQLInvalidAuthorizationSpecException("denied", "28000", 1045))
        assertEquals("server.check.database.denied", key(wrapped))
    }

    @Test
    fun `anything else keeps the driver text`() {
        val message = DatabaseFailure.explain(SQLException("Something odd", "HY000", 1105), database)
        assertEquals("server.check.error", message.key)
        assertEquals(listOf<Any?>("Something odd"), message.args)
    }
}
