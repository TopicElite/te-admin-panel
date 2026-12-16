package de.topicelite.admin_panel.security

import org.junit.jupiter.api.Test
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Reading the container's gateways from `/proc/net/route`. */
class NetworkGatewaysTest {

    private val header = "Iface\tDestination\tGateway \tFlags\tRefCnt\tUse\tMetric\tMask\t\tMTU\tWindow\tIRTT"

    /** The table prints addresses in the machine's byte order; the tests write them the same way. */
    private fun hex(dotted: String): String {
        val octets = dotted.split('.').map { it.toInt() }
        val ordered = if (ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN) octets.reversed() else octets
        return ordered.joinToString("") { "%02X".format(it) }
    }

    private fun route(iface: String, destination: String, gateway: String, flags: String, mask: String) =
        "$iface\t${hex(destination)}\t${hex(gateway)}\t$flags\t0\t0\t0\t${hex(mask)}\t0\t0\t0"

    @Test
    fun `default route and connected networks of a container in two networks`() {
        val found = NetworkGateways.parse(listOf(
            header,
            route("eth0", "0.0.0.0", "172.18.0.1", "0003", "0.0.0.0"),
            route("eth0", "172.18.0.0", "0.0.0.0", "0001", "255.255.0.0"),
            route("eth1", "172.28.0.0", "0.0.0.0", "0001", "255.255.0.0"),
        ))
        assertEquals("172.18.0.1", found.default?.hostAddress)
        assertEquals(listOf("172.18.0.1", "172.28.0.1"), found.all.map { it.hostAddress })
    }

    @Test
    fun `routes that are down, host routes and broken lines are skipped`() {
        val found = NetworkGateways.parse(listOf(
            header,
            route("eth0", "0.0.0.0", "10.0.0.1", "0002", "0.0.0.0"),
            route("eth0", "10.9.9.9", "0.0.0.0", "0005", "255.255.255.255"),
            route("eth0", "10.1.0.0", "0.0.0.0", "0001", "255.255.255.254"),
            "eth0\tnothex\t00000000\t0001",
        ))
        assertNull(found.default)
        assertEquals(emptySet(), found.all)
    }

    @Test
    fun `a missing table means no gateway`() {
        assertEquals(NetworkGateways.NONE, NetworkGateways.detect(Path.of("does-not-exist", "route")))
        val table = Files.createTempFile("route", ".txt")
        try {
            Files.writeString(table, header + "\n" + route("eth0", "0.0.0.0", "172.18.0.1", "0003", "0.0.0.0") + "\n")
            assertEquals("172.18.0.1", NetworkGateways.detect(table).default?.hostAddress)
        } finally {
            Files.delete(table)
        }
    }
}
