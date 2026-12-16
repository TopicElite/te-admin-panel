package de.topicelite.admin_panel.security

import de.topicelite.admin_panel.utils.ClientAddress
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment
import org.springframework.mock.web.MockHttpServletRequest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `panel.trusted-proxies` and the client address behind proxies (`docs/security.md`, "Client address"). */
class TrustedProxiesTest {

    @AfterEach
    fun reset() = ClientAddress.install(TrustedProxies.LOOPBACK_ONLY)

    private fun request(peer: String, vararg forwardedFor: String) = MockHttpServletRequest("GET", "/x").apply {
        remoteAddr = peer
        forwardedFor.forEach { addHeader("X-Forwarded-For", it) }
    }

    @Test
    fun `without the property only a proxy on loopback is believed`() {
        assertEquals("198.51.100.4", ClientAddress.of(request("127.0.0.1", "10.6.6.6, 198.51.100.4")))
        assertEquals("198.51.100.4", ClientAddress.of(request("::1", "198.51.100.4")))
        assertEquals("172.18.0.1", ClientAddress.of(request("172.18.0.1", "198.51.100.4")), "Docker gateway is no proxy by default")
        assertEquals("203.0.113.7", ClientAddress.of(request("203.0.113.7", "10.6.6.6")), "a forged header from a client")
        assertEquals("127.0.0.1", ClientAddress.of(request("127.0.0.1")))
    }

    @Test
    fun `a configured network is believed, the client part of the header never`() {
        ClientAddress.install(TrustedProxies.parse("172.18.0.0/16"))
        assertEquals("198.51.100.4", ClientAddress.of(request("172.18.0.1", "198.51.100.4")))
        // Client sends "X-Forwarded-For: 10.6.6.6", the proxy appends the real peer on the right
        assertEquals("198.51.100.4", ClientAddress.of(request("172.18.0.5", "10.6.6.6, 198.51.100.4")))
        assertEquals("203.0.113.7", ClientAddress.of(request("203.0.113.7", "10.6.6.6")))
    }

    @Test
    fun `a chain of trusted proxies is walked from the right`() {
        ClientAddress.install(TrustedProxies.parse("10.0.0.0/8, 172.18.0.2"))
        assertEquals("198.51.100.4", ClientAddress.of(request("172.18.0.2", "10.6.6.6, 198.51.100.4", "10.1.1.1")))
        assertEquals("10.6.6.6", ClientAddress.of(request("172.18.0.2", "10.6.6.6, 10.1.1.1")),
            "the leftmost entry is taken when everything else is a proxy")
    }

    @Test
    fun `IPv6 networks and IPv4-mapped peers`() {
        ClientAddress.install(TrustedProxies.parse("fd00::/8"))
        assertEquals("2001:db8::7", ClientAddress.of(request("fd12:3456::1", "2001:db8::7")))
        assertEquals("2001:db8::7", ClientAddress.of(request("::ffff:127.0.0.1", "2001:db8::7")))
    }

    @Test
    fun `entries that are no IP literal are refused, never resolved`() {
        val invalid = mutableListOf<String>()
        val proxies = TrustedProxies.parse("proxy.example.com, 300.1.1.1, 10.0.0.0/33, 192.168.1.1/24, ::1/129", onInvalid = invalid::add)
        assertEquals(listOf("proxy.example.com", "300.1.1.1", "10.0.0.0/33", "::1/129"), invalid)
        assertTrue(proxies.contains("192.168.1.200"))
        assertFalse(proxies.contains("192.168.2.1"))
        assertFalse(proxies.contains("localhost"))
        assertNull(IpRange.literal("example.com"))
        assertNull(IpRange.literal("1.2.3"))
    }

    @Test
    fun `the installer reads the property at start-up`() {
        TrustedProxies.Installer(MockEnvironment().withProperty(TrustedProxies.PROPERTY, "172.18.0.1"), NetworkGateways.NONE)
        assertEquals("198.51.100.4", ClientAddress.of(request("172.18.0.1", "198.51.100.4")))
        TrustedProxies.Installer(MockEnvironment(), NetworkGateways.NONE)
        assertEquals("172.18.0.1", ClientAddress.of(request("172.18.0.1", "198.51.100.4")))
    }

    private val gateway = NetworkGateways(
        default = IpRange.literal("172.28.0.1"),
        all = setOf(IpRange.literal("172.28.0.1")!!),
    )

    @Test
    fun `a client forwarded through the gateway cannot forge its address behind a listed network`() {
        // Proxy container 172.28.0.10; Docker Desktop hands every client to it as the gateway 172.28.0.1
        ClientAddress.install(TrustedProxies.parse("172.16.0.0/12", gateway))
        assertEquals("172.28.0.1", ClientAddress.of(request("172.28.0.10", "1.2.3.4, 172.28.0.1")),
            "the gateway entry is where believing stops, the client's own entry is ignored")
        assertEquals("172.28.0.1", ClientAddress.of(request("172.28.0.10", "1.2.3.4, 10.6.6.6, 172.28.0.1")))
    }

    @Test
    fun `the fixed proxy address alone is enough and never forgeable`() {
        ClientAddress.install(TrustedProxies.parse("172.28.0.10", gateway))
        assertEquals("172.28.0.1", ClientAddress.of(request("172.28.0.10", "1.2.3.4, 172.28.0.1")))
        assertEquals("198.51.100.4", ClientAddress.of(request("172.28.0.10", "198.51.100.4")))
        assertEquals("172.28.0.1", ClientAddress.of(request("172.28.0.1", "1.2.3.4")), "the gateway is not listed")
    }

    @Test
    fun `the keyword gateway trusts the host proxy as the direct peer`() {
        ClientAddress.install(TrustedProxies.parse("gateway", gateway))
        assertEquals("198.51.100.4", ClientAddress.of(request("172.28.0.1", "10.6.6.6, 198.51.100.4")))
        assertEquals("203.0.113.7", ClientAddress.of(request("203.0.113.7", "10.6.6.6")))
        assertTrue(TrustedProxies.parse("gateway", gateway).networksWithGateway().isEmpty())
    }

    @Test
    fun `without a detected gateway the keyword adds nothing`() {
        val invalid = mutableListOf<String>()
        val proxies = TrustedProxies.parse("GATEWAY", NetworkGateways.NONE, invalid::add)
        assertTrue(invalid.isEmpty())
        assertFalse(proxies.contains("172.28.0.1"))
    }

    @Test
    fun `a listed network that contains the gateway is reported`() {
        val found = TrustedProxies.parse("172.16.0.0/12, 10.0.0.0/8, 172.28.0.10", gateway).networksWithGateway()
        assertEquals(listOf("172.16.0.0/12"), found.map { it.first.toString() })
    }
}
