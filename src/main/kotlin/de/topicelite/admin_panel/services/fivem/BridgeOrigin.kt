package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.security.IpRange
import java.net.InetAddress
import java.net.URI

/**
 * Which addresses may send requests for a server's bridge: the host of its bridge address (an IP as written,
 * a host name resolved) plus the allowed senders a person entered on the server page
 * ([de.topicelite.admin_panel.gameserver.GameServer.bridgeAllowedSources], addresses or networks). The
 * signature is checked before and stays required: this only narrows who may use a valid key.
 *
 * Without a bridge address and without allowed senders there is nothing to compare: only the signature counts.
 */
class BridgeOrigin private constructor(private val hostAddresses: Set<InetAddress>, private val hostNames: Set<String>, private val ranges: List<IpRange>) {

    /** Nothing configured: every address passes (the signature still has to match). */
    val unrestricted: Boolean get() = hostAddresses.isEmpty() && hostNames.isEmpty() && ranges.isEmpty()

    fun allows(remoteAddress: String): Boolean {
        if (unrestricted) return true
        if (remoteAddress in hostNames) return true
        val ip = IpRange.literal(remoteAddress) ?: return false
        return ip in hostAddresses || ranges.any { it.contains(ip) }
    }

    /** For the log line: what was compared. */
    override fun toString(): String =
        (hostAddresses.map { it.hostAddress } + hostNames + ranges.map { it.toString() }).distinct().joinToString(", ")

    companion object {
        /** Smallest network prefixes accepted as allowed sender: no "everyone" by a typo like `0.0.0.0/0`. */
        const val MIN_IPV4_PREFIX = 16
        const val MIN_IPV6_PREFIX = 48
        const val MAX_LENGTH = 500

        fun of(bridgeUrl: String, allowedSources: String?, resolve: (String) -> List<InetAddress> = ::resolveHost): BridgeOrigin {
            val host = runCatching { URI(bridgeUrl).host }.getOrNull()?.removeSurrounding("[", "]")?.takeIf { it.isNotBlank() }
            val addresses = host?.let { IpRange.literal(it)?.let { ip -> listOf(ip) } ?: runCatching { resolve(it) }.getOrDefault(emptyList()) }.orEmpty()
            // An unresolvable host name still counts as written: a proxy may hand it over as the address
            val names = setOfNotNull(host?.takeIf { addresses.isEmpty() })
            return BridgeOrigin(addresses.toSet(), names, entries(allowedSources).mapNotNull { IpRange.parse(it) })
        }

        /** The entries of the allowed-senders field: separated by commas, spaces or line breaks. */
        fun entries(allowedSources: String?): List<String> =
            allowedSources.orEmpty().split(',', ';', ' ', '\n', '\r', '\t').map { it.trim() }.filter { it.isNotEmpty() }

        /** `null` when [entry] is an address or a network of at least [MIN_IPV4_PREFIX]/[MIN_IPV6_PREFIX] bits. */
        fun problem(entry: String): EntryProblem? {
            val range = IpRange.parse(entry) ?: return EntryProblem.NOT_AN_ADDRESS
            val ipv4 = IpRange.literal(entry.substringBefore('/'))?.address?.size == IPV4_BYTES
            return EntryProblem.TOO_WIDE.takeIf { range.prefix < if (ipv4) MIN_IPV4_PREFIX else MIN_IPV6_PREFIX }
        }

        /** Adds [address] to [allowedSources] unless it is already in there. */
        fun withAddress(allowedSources: String?, address: String): String =
            (entries(allowedSources) + address).distinct().joinToString(", ")

        private const val IPV4_BYTES = 4

        private fun resolveHost(host: String): List<InetAddress> = InetAddress.getAllByName(host).toList()
    }

    enum class EntryProblem { NOT_AN_ADDRESS, TOO_WIDE }
}
