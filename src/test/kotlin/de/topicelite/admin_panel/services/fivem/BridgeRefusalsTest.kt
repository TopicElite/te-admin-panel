package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.BridgeConnection
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.security.PublicRateLimits
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ERR-002/DOK-007: a refused bridge request is visible without the log, and the Docker case is solvable. */
class BridgeRefusalsTest {

    @Test
    fun `an origin refusal stays open until a request is admitted`() {
        val refusals = BridgeRefusals()
        refusals.refused("live", "172.21.0.1", BridgeRefusalReason.ORIGIN, "/api/fivem/player/join")
        assertEquals("172.21.0.1", refusals.openOriginRefusal("live")?.address)
        assertEquals(listOf("live"), refusals.open().map { it.serverKey })

        refusals.admitted("live", "172.21.0.1")
        assertNull(refusals.openOriginRefusal("live"))
        assertTrue(refusals.open().isEmpty())
        assertNotNull(refusals.lastRefusal("live"), "the last refusal stays visible on the server page")
    }

    @Test
    fun `not the main server is no card, a changed server starts over`() {
        val refusals = BridgeRefusals()
        refusals.refused("dev", "198.51.100.2", BridgeRefusalReason.NOT_MAIN_SERVER, "/api/fivem/player/join")
        refusals.refusedUnknownKey("203.0.113.5", "/api/fivem/player/join")
        assertEquals(listOf(null), refusals.open().map { it.serverKey }, "only the unknown key needs a person")
        assertNull(refusals.openOriginRefusal("dev"))

        refusals.refused("live", "172.21.0.1", BridgeRefusalReason.ORIGIN, "/x")
        refusals.onServerChanged(GameServerChangedEvent(1, ServerKey("live"), deleted = false))
        assertNull(refusals.lastRefusal("live"))
        assertNull(refusals.lastUnknownKey())
    }

    @Test
    fun `docker case - refused with the gateway address, admitted once it is allowed`() {
        val main = GameServer().apply { key = "live"; primaryServer = true; id = 1; bridgeUrl = "http://198.51.100.9:30120/te_bridge" }
        val dev = GameServer().apply { key = "dev"; id = 2 }
        val primary = mock(PrimaryServer::class.java)
        `when`(primary.main()).thenReturn(main)
        val connections = mock(GameServerConnections::class.java)
        `when`(connections.bridge(main)).thenReturn(BridgeConnection("http://198.51.100.9:30120/te_bridge", "live-key"))
        `when`(connections.bridge(dev)).thenReturn(BridgeConnection("http://198.51.100.20:30120/te_bridge", "dev-key"))
        val servers = mock(GameServerService::class.java)
        `when`(servers.all()).thenReturn(listOf(main, dev))
        val refusals = BridgeRefusals()
        val filter = FiveMApiKeyFilterService(primary, servers, connections, BridgeReplayGuard(), PublicRateLimits { Instant.now() }, refusals)

        // More than the failure budget: a refused sender with a valid signature never blocks the address
        repeat(PublicRateLimits.BRIDGE_FAILURES_PER_MINUTE + 2) {
            assertEquals(403, send(filter, "172.21.0.1", "live-key").status)
        }
        val refusal = refusals.lastRefusal("live")!!
        assertEquals("172.21.0.1", refusal.address)
        assertEquals(BridgeRefusalReason.ORIGIN, refusal.reason)
        assertEquals("/api/fivem/players", refusal.path)

        main.bridgeAllowedSources = "172.21.0.1"
        assertEquals(200, send(filter, "172.21.0.1", "live-key").status)
        assertEquals("172.21.0.1", refusals.lastAdmitted("live")?.address)
        assertNull(refusals.openOriginRefusal("live"))

        val notMain = send(filter, "198.51.100.20", "dev-key")
        assertEquals(403, notMain.status)
        assertTrue(notMain.contentAsString.contains("NOT_MAIN_SERVER"))
        assertEquals(BridgeRefusalReason.NOT_MAIN_SERVER, refusals.lastRefusal("dev")?.reason)

        assertEquals(401, send(filter, "203.0.113.5", "guess").status)
        assertEquals("203.0.113.5", refusals.lastUnknownKey()?.address)
    }

    private fun send(filter: FiveMApiKeyFilterService, address: String, key: String): MockHttpServletResponse {
        val headers = BridgeSignature.headers(key, "GET", "/api/fivem/players", ByteArray(0), Instant.now().epochSecond)
        val request = MockHttpServletRequest("GET", "/api/fivem/players").apply {
            remoteAddr = address
            headers.forEach { (name, value) -> addHeader(name, value) }
        }
        val response = MockHttpServletResponse()
        filter.doFilter(request, response, MockFilterChain())
        return response
    }
}
