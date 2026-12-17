package de.topicelite.admin_panel.security

import de.topicelite.admin_panel.gameserver.BridgeConnection
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.services.fivem.BridgeRefusals
import de.topicelite.admin_panel.services.fivem.BridgeReplayGuard
import de.topicelite.admin_panel.services.fivem.BridgeSignature
import de.topicelite.admin_panel.services.fivem.FiveMApiKeyFilterService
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

/** Rate limits: the sliding window, the limits per address and the bridge counting only failures (`docs/security.md`). */
class RateLimitTest {

    private var now = Instant.parse("2026-12-02T12:00:00Z")

    @Test
    fun `the window frees a slot once the oldest hit is older than the window`() {
        val limiter = SlidingWindowRateLimiter { now }
        repeat(3) { assertNull(limiter.tryAcquire("k", 3, 60)) }
        assertEquals(60L, limiter.tryAcquire("k", 3, 60))
        assertNull(limiter.tryAcquire("other", 3, 60), "keys are separate")

        now = now.plusSeconds(59)
        assertEquals(1L, limiter.tryAcquire("k", 3, 60))
        now = now.plusSeconds(1)
        assertNull(limiter.tryAcquire("k", 3, 60))
    }

    @Test
    fun `blockedFor looks without counting`() {
        val limiter = SlidingWindowRateLimiter { now }
        assertNull(limiter.blockedFor("k", 1, 60))
        assertNull(limiter.blockedFor("k", 1, 60))
        assertNull(limiter.tryAcquire("k", 1, 60))
        assertNotNull(limiter.blockedFor("k", 1, 60))
    }

    @Test
    fun `login and setup are limited per address, each on its own`() {
        val limits = PublicRateLimits { now }
        repeat(PublicRateLimits.LOGIN_PER_MINUTE) { assertNull(limits.login("198.51.100.1")) }
        assertNotNull(limits.login("198.51.100.1"))
        assertNull(limits.login("198.51.100.2"))
        assertNull(limits.setup("198.51.100.1"), "setup has its own budget")
    }

    @Test
    fun `the bridge blocks an address only after failed requests`() {
        val main = GameServer().apply { key = "main"; primaryServer = true; id = 1 }
        val primary = mock(PrimaryServer::class.java)
        `when`(primary.main()).thenReturn(main)
        val connections = mock(GameServerConnections::class.java)
        `when`(connections.bridge(main)).thenReturn(BridgeConnection("http://198.51.100.9:30120/te_bridge", "right-key"))
        val servers = mock(GameServerService::class.java)
        `when`(servers.all()).thenReturn(listOf(main))
        val filter = FiveMApiKeyFilterService(primary, servers, connections, BridgeReplayGuard(), PublicRateLimits { now }, BridgeRefusals())

        // The game server itself is never limited
        repeat(PublicRateLimits.BRIDGE_FAILURES_PER_MINUTE * 3) {
            assertEquals(200, bridge(filter, "198.51.100.9", "right-key").status)
        }

        repeat(PublicRateLimits.BRIDGE_FAILURES_PER_MINUTE) {
            assertEquals(401, bridge(filter, "203.0.113.5", "guess-$it").status)
        }
        val blocked = bridge(filter, "203.0.113.5", "right-key")
        assertEquals(429, blocked.status)
        assertNotNull(blocked.getHeader("Retry-After"))
        assertTrue(bridge(filter, "198.51.100.9", "right-key").status == 200, "other addresses go on")

        now = now.plusSeconds(61)
        assertEquals(403, bridge(filter, "203.0.113.5", "right-key").status, "after the window the address check runs again")
    }

    private fun bridge(filter: FiveMApiKeyFilterService, address: String, key: String): MockHttpServletResponse {
        // Signed with the real clock: the replay guard compares with it, the rate limiter uses `now`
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
