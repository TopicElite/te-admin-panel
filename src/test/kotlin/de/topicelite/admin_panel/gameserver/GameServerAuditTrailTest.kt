package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.atLeast
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The server log holds what was chosen, not the defaults of connections the server does not use (P-003). */
class GameServerAuditTrailTest {

    private val repository: PanelAuditEntryRepository = mock(PanelAuditEntryRepository::class.java)
    private val trail = GameServerAuditTrail(repository)

    private fun subjects(): List<String> {
        val captor = ArgumentCaptor.forClass(PanelAuditEntry::class.java)
        verify(repository, atLeast(1)).save(captor.capture())
        return captor.allValues.map { it.subject }
    }

    @Test
    fun `a server without SSH and database logs no default ports`() {
        trail.created(GameServer(key = "live", name = "Live", resourcesPath = "/servers/live/resources"), "Owner (1)")

        val subjects = subjects()
        assertTrue("live:resourcesPath" in subjects)
        assertFalse("live:sshPort" in subjects)
        assertFalse("live:databasePort" in subjects)
    }

    @Test
    fun `the ports count once their host is set`() {
        trail.created(GameServer(key = "test", name = "Test", sshHost = "10.0.0.5", databaseHost = "10.0.0.6"), "Owner (1)")

        val subjects = subjects()
        assertTrue("test:sshPort" in subjects)
        assertTrue("test:databasePort" in subjects)
    }

    @Test
    fun `setting a host later logs its port with it`() {
        val server = GameServer(key = "dev", name = "Dev")
        val before = trail.snapshot(server)
        server.sshHost = "10.0.0.5"
        trail.fieldChanges(server, before, "Owner (1)")

        assertEquals(listOf("dev:sshHost", "dev:sshPort"), subjects())
    }
}
