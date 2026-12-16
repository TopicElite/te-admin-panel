package de.topicelite.admin_panel.security

import java.net.InetAddress

/** An IPv4 or IPv6 network: address plus prefix length. A single address has the full prefix. */
class IpRange private constructor(private val network: ByteArray, val prefix: Int) {

    /** 32 for IPv4, 128 for IPv6: a range with this [prefix] is a single address. */
    val bits: Int get() = network.size * 8

    fun contains(address: InetAddress): Boolean {
        val bytes = address.address
        if (bytes.size != network.size) return false
        val fullBytes = prefix / 8
        for (i in 0 until fullBytes) if (bytes[i] != network[i]) return false
        val rest = prefix % 8
        if (rest == 0) return true
        val mask = (0xFF shl (8 - rest)) and 0xFF
        return (bytes[fullBytes].toInt() and mask) == (network[fullBytes].toInt() and mask)
    }

    override fun toString(): String = "${InetAddress.getByAddress(network).hostAddress}/$prefix"

    companion object {
        private val IPV4 = Regex("\\d{1,3}(\\.\\d{1,3}){3}")
        private val IPV6 = Regex("[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*")

        /** `address` or `address/prefix`; `null` if it is no IP literal or the prefix does not fit. */
        fun parse(text: String): IpRange? {
            val address = literal(text.substringBefore('/')) ?: return null
            val bits = address.address.size * 8
            val prefix = if ('/' in text) text.substringAfter('/').toIntOrNull() ?: return null else bits
            if (prefix !in 0..bits) return null
            return IpRange(address.address, prefix)
        }

        /**
         * IP literal to address, **without** a DNS lookup (`InetAddress.getByName` would resolve host names).
         * Accepts `[::1]` and drops an IPv6 zone (`%eth0`); IPv4-mapped IPv6 comes back as IPv4.
         */
        fun literal(text: String): InetAddress? {
            val candidate = text.trim().removePrefix("[").removeSuffix("]").substringBefore('%')
            return when {
                IPV4.matches(candidate) -> ipv4(candidate)
                // With a colon Java parses an IPv6 literal and never asks DNS
                IPV6.matches(candidate) -> runCatching { InetAddress.getByName(candidate) }.getOrNull()
                else -> null
            }
        }

        private fun ipv4(dotted: String): InetAddress? =
            dotted.split('.').map { it.toInt() }
                .takeIf { octets -> octets.all { it in 0..255 } }
                ?.let { octets -> InetAddress.getByAddress(ByteArray(4) { octets[it].toByte() }) }
    }
}
