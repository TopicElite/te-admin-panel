package de.topicelite.admin_panel.gameserver

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** The connection check names MariaDB as MariaDB, although MySQL Connector/J reports it as "MySQL". */
class DatabaseProductTest {
    @Test
    fun `mariadb behind the mysql driver is shown as mariadb with its own version`() {
        assertEquals("MariaDB" to "10.11.6", GameServerConnectionCheck.databaseProduct("MySQL", "5.5.5-10.11.6-MariaDB-0+deb12u1"))
        assertEquals("MariaDB" to "11.4.2", GameServerConnectionCheck.databaseProduct("MariaDB", "11.4.2-MariaDB"))
        assertEquals("MySQL" to "8.4.0", GameServerConnectionCheck.databaseProduct("MySQL", "8.4.0"))
    }
}
