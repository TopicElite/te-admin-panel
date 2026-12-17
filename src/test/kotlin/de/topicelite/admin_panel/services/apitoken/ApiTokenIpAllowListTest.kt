package de.topicelite.admin_panel.services.apitoken

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** IP binding of tokens: literals only, no networks that are too wide, IPv4 and IPv6. */
class ApiTokenIpAllowListTest {

    @Test
    fun `leer oder kaputt passt auf keine IP`() {
        assertNull(ApiTokenIpAllowList.normalize("  "))
        assertFalse(ApiTokenIpAllowList.matches(null, "198.51.100.1"))
        assertFalse(ApiTokenIpAllowList.matches("", "198.51.100.1"))
        assertFalse(ApiTokenIpAllowList.matches("kaputt", "198.51.100.1"))
        assertFalse(ApiTokenIpAllowList.matches("0.0.0.0/0", "198.51.100.1"))
        assertFalse(ApiTokenIpAllowList.matches("::/0", "2a02:810::1"))
    }

    @Test
    fun `normalisiert und entfernt Doppelte`() {
        assertEquals("203.0.113.7,2a02:810:0:0:0:0:0:0/48",
            ApiTokenIpAllowList.normalize("203.0.113.7, 203.0.113.7\n2a02:810::/48"))
    }

    @Test
    fun `Hostnamen und Unsinn werden abgewiesen`() {
        listOf("example.com", "localhost", "1.2.3", "300.1.1.1", "1.2.3.4/33", "abc").forEach {
            assertFailsWith<ApiTokenException>(it) { ApiTokenIpAllowList.normalize(it) }
        }
    }

    @Test
    fun `zu breite Netze werden abgewiesen`() {
        assertFailsWith<ApiTokenException> { ApiTokenIpAllowList.normalize("0.0.0.0/0") }
        assertFailsWith<ApiTokenException> { ApiTokenIpAllowList.normalize("10.0.0.0/8") }
        assertFailsWith<ApiTokenException> { ApiTokenIpAllowList.normalize("2a02::/16") }
    }

    @Test
    fun `hoechstens fuenf Eintraege`() {
        assertFailsWith<ApiTokenException> { ApiTokenIpAllowList.normalize((1..6).joinToString(",") { "203.0.113.$it" }) }
    }

    @Test
    fun `Netze und einzelne Adressen passen`() {
        val stored = ApiTokenIpAllowList.normalize("203.0.113.0/24, 2a02:810::/48")
        assertTrue(ApiTokenIpAllowList.matches(stored, "203.0.113.99"))
        assertFalse(ApiTokenIpAllowList.matches(stored, "203.0.114.1"))
        assertTrue(ApiTokenIpAllowList.matches(stored, "2a02:810:0:ffff::1"))
        assertFalse(ApiTokenIpAllowList.matches(stored, "2a02:811::1"))
        assertFalse(ApiTokenIpAllowList.matches(stored, null))
        assertFalse(ApiTokenIpAllowList.matches(stored, "unknown"))
    }

    @Test
    fun `IPv4 in IPv6 verpackt zaehlt als IPv4`() {
        assertTrue(ApiTokenIpAllowList.matches("203.0.113.7", "::ffff:203.0.113.7"))
    }
}
