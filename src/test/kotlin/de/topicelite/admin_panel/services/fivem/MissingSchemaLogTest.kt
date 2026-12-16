package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import java.sql.SQLException
import java.sql.SQLSyntaxErrorException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MissingSchemaLogTest {

    private val unknownColumn = SQLSyntaxErrorException("Unknown column 'einreise' in 'WHERE'", "42S22", 1054)
    private val noTable = SQLSyntaxErrorException("Table 'fivem.te_jobs' doesn't exist", "42S02", 1146)

    @Test
    fun `missing tables and columns are recognised, other errors are not`() {
        val log = MissingSchemaLog()
        assertTrue(log.isMissingSchemaObject(unknownColumn))
        assertTrue(log.isMissingSchemaObject(noTable))
        assertFalse(log.isMissingSchemaObject(SQLException("Access denied for user", "28000", 1045)))
    }

    @Test
    fun `each gap is reported once until a server or module changes`() {
        val log = MissingSchemaLog()
        assertTrue(log.firstTime(unknownColumn))
        assertFalse(log.firstTime(unknownColumn))
        assertTrue(log.firstTime(noTable))

        log.onModuleToggled(ModuleToggledEvent("immigration", true))
        assertTrue(log.firstTime(unknownColumn))

        log.onServerChanged(GameServerChangedEvent(1, ServerKey("test"), deleted = false))
        assertTrue(log.firstTime(unknownColumn))
    }
}
