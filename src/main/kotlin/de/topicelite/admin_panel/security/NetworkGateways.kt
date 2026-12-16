package de.topicelite.admin_panel.security

import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path

/**
 * The IPv4 gateways of the networks this process is attached to, read from the Linux routing table
 * (`/proc/net/route`); nothing elsewhere.
 *
 * In a container the gateway is the address Docker uses for everything it forwards into the network: a reverse
 * proxy on the host (through the published port) and, with Docker Desktop, rootless Docker or the userland proxy,
 * **every client** that reaches a published port. [TrustedProxies] needs to know it, so that a client arriving
 * through the gateway can never pass as a proxy inside an `X-Forwarded-For` chain.
 *
 * @property default gateway of the default route, the one the keyword `gateway` in `panel.trusted-proxies` names
 * @property all [default] plus the first host address of every directly connected network, where Docker puts a
 *   network's gateway unless the Compose file says otherwise (a container attached to a second, proxy network)
 */
data class NetworkGateways(val default: InetAddress?, val all: Set<InetAddress>) {

    companion object {
        val NONE = NetworkGateways(null, emptySet())

        private val ROUTE_TABLE: Path = Path.of("/proc/net/route")

        private const val RTF_UP = 0x1
        private const val RTF_GATEWAY = 0x2
        private const val RTF_HOST = 0x4

        /** Reads [table]; [NONE] when it is missing or unreadable (not Linux, restricted `/proc`). */
        fun detect(table: Path = ROUTE_TABLE): NetworkGateways =
            runCatching { if (Files.isReadable(table)) parse(Files.readAllLines(table)) else NONE }.getOrDefault(NONE)

        /**
         * Parses the lines of `/proc/net/route` (header first). Addresses there are 32-bit values in the byte
         * order of the machine, printed as hex: `010012AC` is `172.18.0.1` on x86 and ARM.
         */
        fun parse(lines: List<String>): NetworkGateways {
            var default: InetAddress? = null
            val all = linkedSetOf<InetAddress>()
            for (line in lines.drop(1)) {
                val fields = line.trim().split(Regex("\\s+"))
                if (fields.size < 8) continue
                val flags = fields[3].toIntOrNull(16) ?: continue
                if (flags and RTF_UP == 0 || flags and RTF_HOST != 0) continue
                val destination = bytes(fields[1]) ?: continue
                val gateway = bytes(fields[2]) ?: continue
                val mask = bytes(fields[7]) ?: continue
                if (flags and RTF_GATEWAY != 0) {
                    val address = InetAddress.getByAddress(gateway)
                    if (mask.all { it == 0.toByte() } && default == null) default = address
                    all += address
                } else {
                    firstHost(destination, mask)?.let { all += it }
                }
            }
            return NetworkGateways(default, all)
        }

        /** `network + 1` of a connected network; `null` for networks too small to have a gateway (/31, /32). */
        private fun firstHost(destination: ByteArray, mask: ByteArray): InetAddress? {
            val prefix = mask.sumOf { Integer.bitCount(it.toInt() and 0xFF) }
            if (prefix == 0 || prefix > 30) return null
            val network = ByteBuffer.wrap(destination).int and ByteBuffer.wrap(mask).int
            return InetAddress.getByAddress(ByteBuffer.allocate(4).putInt(network + 1).array())
        }

        /** Hex value of the routing table → address bytes in network order. */
        private fun bytes(hex: String): ByteArray? {
            if (hex.length != 8) return null
            val value = hex.toLongOrNull(16)?.toInt() ?: return null
            return ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).putInt(value).array()
        }
    }
}
