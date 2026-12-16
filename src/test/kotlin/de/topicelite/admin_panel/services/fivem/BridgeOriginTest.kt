package de.topicelite.admin_panel.services.fivem

import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Who may send for a bridge: its host plus the allowed senders (`docs/bridge.md`, "Panel in Docker"). */
class BridgeOriginTest {

    private val dockerHost = { host: String -> if (host == "host.docker.internal") listOf(InetAddress.getByName("192.168.65.254")) else error("no DNS: $host") }

    @Test
    fun `the bridge host counts, as IP or resolved name`() {
        assertTrue(BridgeOrigin.of("http://198.51.100.9:30120/te_bridge", null).allows("198.51.100.9"))
        assertFalse(BridgeOrigin.of("http://198.51.100.9:30120/te_bridge", null).allows("198.51.100.10"))
        assertTrue(BridgeOrigin.of("http://[::1]:30120/te_bridge", null).allows("0:0:0:0:0:0:0:1"), "IPv6 compared as address, not as text")
        val docker = BridgeOrigin.of("http://host.docker.internal:30120/te_bridge", null, dockerHost)
        assertTrue(docker.allows("192.168.65.254"))
        assertFalse(docker.allows("172.21.0.1"), "Docker: requests come from the gateway, not from the name's address")
    }

    @Test
    fun `allowed senders add addresses and networks`() {
        val docker = BridgeOrigin.of("http://host.docker.internal:30120/te_bridge", "172.21.0.1, 10.8.0.0/24", dockerHost)
        assertTrue(docker.allows("172.21.0.1"))
        assertTrue(docker.allows("10.8.0.77"))
        assertFalse(docker.allows("10.8.1.1"))
        assertTrue(docker.allows("192.168.65.254"), "the host still counts")
        assertFalse(docker.allows("not-an-ip"))
    }

    @Test
    fun `without address and senders only the signature counts`() {
        assertTrue(BridgeOrigin.of("", null).unrestricted)
        assertTrue(BridgeOrigin.of("", "").allows("203.0.113.1"))
        assertFalse(BridgeOrigin.of("", "172.21.0.1").allows("203.0.113.1"), "senders alone restrict too")
    }

    @Test
    fun `an unresolvable host name counts only as written`() {
        val origin = BridgeOrigin.of("http://fivem:30120/te_bridge", null) { error("no DNS") }
        assertFalse(origin.unrestricted)
        assertTrue(origin.allows("fivem"))
        assertFalse(origin.allows("172.21.0.1"))
    }

    @Test
    fun `entries must be addresses or networks that are not too wide`() {
        assertNull(BridgeOrigin.problem("172.21.0.1"))
        assertNull(BridgeOrigin.problem("172.16.0.0/16"))
        assertNull(BridgeOrigin.problem("fd00:1::/48"))
        assertEquals(BridgeOrigin.EntryProblem.TOO_WIDE, BridgeOrigin.problem("0.0.0.0/0"))
        assertEquals(BridgeOrigin.EntryProblem.TOO_WIDE, BridgeOrigin.problem("10.0.0.0/8"))
        assertEquals(BridgeOrigin.EntryProblem.TOO_WIDE, BridgeOrigin.problem("::/0"))
        assertEquals(BridgeOrigin.EntryProblem.NOT_AN_ADDRESS, BridgeOrigin.problem("*"))
        assertEquals(BridgeOrigin.EntryProblem.NOT_AN_ADDRESS, BridgeOrigin.problem("example.com"))
        assertEquals(BridgeOrigin.EntryProblem.NOT_AN_ADDRESS, BridgeOrigin.problem("10.0.0.1/40"))
    }

    @Test
    fun `entries are split by commas, spaces and lines, an added address only once`() {
        assertEquals(listOf("a", "b", "c"), BridgeOrigin.entries(" a,b\nc ;"))
        assertEquals("10.0.0.1, 172.21.0.1", BridgeOrigin.withAddress("10.0.0.1", "172.21.0.1"))
        assertEquals("172.21.0.1", BridgeOrigin.withAddress("172.21.0.1", "172.21.0.1"))
        assertEquals("172.21.0.1", BridgeOrigin.withAddress(null, "172.21.0.1"))
    }

    @Test
    fun `generated keys are 64 hex digits and differ`() {
        val keys = List(20) { BridgeKeys.generate() }
        assertTrue(keys.all { Regex("[0-9a-f]{64}").matches(it) })
        assertEquals(keys.size, keys.toSet().size)
    }
}
