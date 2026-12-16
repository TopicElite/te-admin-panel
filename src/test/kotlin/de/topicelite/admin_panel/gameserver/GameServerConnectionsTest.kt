package de.topicelite.admin_panel.gameserver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class GameServerConnectionsTest {

    @Test
    fun `IPv6 hosts are bracketed in a URI, names and IPv4 stay as they are`() {
        assertEquals("[fe80::1]", uriHost("fe80::1"))
        assertEquals("192.0.2.5", uriHost("192.0.2.5"))
        assertEquals("db.example.org", uriHost("db.example.org"))
    }

    @Test
    fun `the JDBC address has no options`() {
        assertEquals("jdbc:mysql://[::1]:3307/fivem", DatabaseConnection("::1", 3307, "fivem", "u", "p").jdbcAddress)
    }

    @Test
    fun `each secret follows its own address`() {
        val server = GameServer(txAdminUrl = "https://tx.example", databaseHost = "db", databasePort = 3306, bridgeUrl = "http://bridge")
        assertEquals("https://tx.example", GameServerSecret.TXADMIN_PASSWORD.recipient(server))
        assertEquals("db:3306", GameServerSecret.DATABASE_PASSWORD.recipient(server))
        assertEquals("http://bridge", GameServerSecret.BRIDGE_KEY.recipient(server))
        val moved = GameServer(txAdminUrl = "https://tx.example", databaseHost = "db", databasePort = 3307, bridgeUrl = "http://bridge")
        assertNotEquals(GameServerSecret.DATABASE_PASSWORD.recipient(server), GameServerSecret.DATABASE_PASSWORD.recipient(moved))
    }
}
