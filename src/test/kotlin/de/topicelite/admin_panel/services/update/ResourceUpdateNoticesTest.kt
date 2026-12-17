package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ResourceUpdate
import de.topicelite.admin_panel.gameserver.ResourceUpdates
import de.topicelite.admin_panel.gameserver.RunningResource
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.settings.SettingsService
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Dashboard lines from the updates te_bridge reported per server. */
class ResourceUpdateNoticesTest {

    private val servers: GameServerService = mock(GameServerService::class.java)
    private val settings: SettingsService = mock(SettingsService::class.java)
    private val notices = ResourceUpdateNotices(servers, settings)

    private val admin = WebUser(user = User(username = "admin", discordIdLong = 222222222222222222L), administratorGranted = true)
    private val member = WebUser(user = User(username = "member", discordIdLong = 333333333333333333L))

    private fun server(key: String, bridge: String?, vararg updates: ResourceUpdate) = GameServer(
        key = key,
        name = key.uppercase(),
        resources = RunningResources.write(listOfNotNull(bridge?.let { RunningResource("te_bridge", it) })),
        resourceUpdates = ResourceUpdates.write(updates.toList()),
    )

    @Test
    fun `admins see one line per update and server, members nothing`() {
        `when`(servers.all()).thenReturn(
            listOf(
                server("live", "1.0.0", ResourceUpdate("te_jobs", "1.0.0", "1.1.0", "https://github.com/o/r/releases/tag/v1.1.0", "1.1.0")),
                server("test", "1.1.0", ResourceUpdate("te_jobs", "1.0.0", "1.1.0", null, "1.1.0")),
            ),
        )
        val card = assertNotNull(notices.card(admin))
        assertEquals(listOf("live", "test"), card.lines.map { it.serverKey })
        assertEquals("1.1.0", card.lines[0].needsBridge, "the running te_bridge 1.0.0 is too old")
        assertNull(card.lines[1].needsBridge)
        assertNull(notices.card(member))
    }

    @Test
    fun `a development state of te_bridge meets the minimum of its own number`() {
        `when`(servers.all()).thenReturn(
            listOf(
                server("dev", "1.1.0-SNAPSHOT", ResourceUpdate("te_jobs", "1.1.0-SNAPSHOT", "1.1.0", null, "1.1.0")),
                server("old", "1.0.5-SNAPSHOT", ResourceUpdate("te_jobs", "1.0.0", "1.1.0", null, "1.1.0")),
                server("next", "1.2.0-SNAPSHOT", ResourceUpdate("te_jobs", "1.2.0-SNAPSHOT", "1.1.0", null, "1.1.0")),
            ),
        )
        val card = assertNotNull(notices.card(admin))
        assertEquals(listOf("dev", "old"), card.lines.map { it.serverKey }, "1.2.0-SNAPSHOT is newer than the release 1.1.0")
        assertNull(card.lines[0].needsBridge, "te_bridge 1.1.0-SNAPSHOT meets te_bridge_min 1.1.0")
        assertEquals("1.1.0", card.lines[1].needsBridge, "te_bridge 1.0.5-SNAPSHOT does not")
    }

    @Test
    fun `no report, an older bridge or nothing newer gives no card`() {
        `when`(servers.all()).thenReturn(
            listOf(
                GameServer(key = "old", name = "Old"),
                server("live", null, ResourceUpdate("te_jobs", "1.1.0", "1.1.0")),
            ),
        )
        assertNull(notices.card(admin))
    }

    @Test
    fun `hiding works for the shown lines until they change`() {
        val first = listOf(server("live", "1.0.0", ResourceUpdate("te_jobs", "1.0.0", "1.1.0")))
        `when`(servers.all()).thenReturn(first)
        val fingerprint = assertNotNull(notices.card(admin)).fingerprint

        assertFalse(notices.dismiss("0000000000000000", "admin"))
        verify(settings, never()).update(ResourceUpdateNotices.DISMISSED, "0000000000000000", "admin")
        assertTrue(notices.dismiss(fingerprint, "admin"))
        verify(settings).update(ResourceUpdateNotices.DISMISSED, fingerprint, "admin")

        `when`(settings.find(ResourceUpdateNotices.DISMISSED)).thenReturn(fingerprint)
        assertNull(notices.card(admin))

        `when`(servers.all()).thenReturn(listOf(server("live", "1.0.0", ResourceUpdate("te_jobs", "1.0.0", "1.2.0"))))
        assertNotNull(notices.card(admin), "a newer version brings the card back")
    }
}
