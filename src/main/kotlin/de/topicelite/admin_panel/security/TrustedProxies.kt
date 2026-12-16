package de.topicelite.admin_panel.security

import de.topicelite.admin_panel.utils.ClientAddress
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component
import java.net.InetAddress

/**
 * Proxies whose `X-Forwarded-For` entry the panel believes (`docs/security.md`, "Client address"): loopback
 * always, plus the addresses and networks in `panel.trusted-proxies` (comma-separated, IPv4/IPv6, optional
 * `/prefix`, or the keyword [GATEWAY_KEYWORD] for the gateway of this container). Read once at start-up;
 * [Installer] hands the list to [ClientAddress].
 *
 * The [gateways] of the panel's own networks ([NetworkGateways]) are trusted at most as the **direct** peer
 * (a reverse proxy on the host that reaches a published port), never as an entry a proxy wrote into
 * `X-Forwarded-For`: such an entry means the proxy got a connection that Docker forwarded through the gateway
 * (Docker Desktop, rootless Docker, userland proxy), i.e. from any client. Believing it would let that client
 * choose its address with a header of its own, for instance when a whole Docker network is listed.
 */
class TrustedProxies(
    private val ranges: List<IpRange>,
    private val gateways: Set<InetAddress> = emptySet(),
) {

    /** Whether the TCP peer [address] (an IP literal as the servlet container reports it) is a trusted proxy. */
    fun contains(address: String): Boolean {
        val ip = IpRange.literal(address) ?: return false
        return ranges.any { it.contains(ip) }
    }

    /**
     * Whether [address], taken from `X-Forwarded-For` behind a trusted proxy, is itself a trusted proxy — never
     * when it is one of the [gateways].
     */
    fun containsForwarded(address: String): Boolean {
        val ip = IpRange.literal(address) ?: return false
        return ip !in gateways && ranges.any { it.contains(ip) }
    }

    /** Configured networks (not single addresses) that contain one of the [gateways]: worth a warning. */
    fun networksWithGateway(): List<Pair<IpRange, InetAddress>> =
        ranges.filter { it.prefix < it.bits && it !in LOOPBACK }
            .flatMap { range -> gateways.filter { range.contains(it) }.map { range to it } }

    private val trustsEveryone: Boolean get() = ranges.any { it.prefix == 0 }

    override fun toString(): String = ranges.joinToString(", ")

    /** Reads `panel.trusted-proxies` at start-up and installs it in [ClientAddress]. */
    @Component
    class Installer(environment: Environment, gateways: NetworkGateways) {
        @Autowired
        constructor(environment: Environment) : this(environment, NetworkGateways.detect())

        private val log = LoggerFactory.getLogger(TrustedProxies::class.java)

        init {
            val raw = environment.getProperty(PROPERTY)
            val proxies = parse(raw, gateways) { log.warn("{} contains '{}', which is no IP address or network; ignored", PROPERTY, it) }
            if (proxies.trustsEveryone) warnTrustsEveryone()
            if (names(raw).any { it.equals(GATEWAY_KEYWORD, ignoreCase = true) } && gateways.default == null) {
                log.warn("{} contains '{}', but this system has no default gateway to read (no /proc/net/route); " +
                    "ignored. List the address of your reverse proxy instead", PROPERTY, GATEWAY_KEYWORD)
            }
            proxies.networksWithGateway().forEach { (range, gateway) -> warnNetworkWithGateway(range, gateway) }
            if (!raw.isNullOrBlank()) log.info("Trusted proxies for X-Forwarded-For: {}", proxies)
            ClientAddress.install(proxies)
        }

        private fun warnTrustsEveryone() {
            log.warn("{} trusts every address: any client can choose the address the panel sees (rate limits, " +
                "bridge IP check, logs). List only your reverse proxies", PROPERTY)
        }

        private fun warnNetworkWithGateway(range: IpRange, gateway: InetAddress) {
            log.warn("{} contains the network {}, which includes this container's gateway {}. With Docker Desktop, " +
                "rootless Docker or the userland proxy every client arrives through that gateway; the panel " +
                "therefore believes the gateway only as the direct peer, never inside X-Forwarded-For. List the " +
                "fixed address of your proxy container instead of a network, or '{}' for a reverse proxy on the host",
                PROPERTY, range, gateway.hostAddress, GATEWAY_KEYWORD)
        }
    }

    companion object {
        const val PROPERTY = "panel.trusted-proxies"

        /** Stands for the default gateway of this container: a reverse proxy on the host reaches the panel there. */
        const val GATEWAY_KEYWORD = "gateway"

        private val LOOPBACK = listOf(IpRange.parse("127.0.0.0/8")!!, IpRange.parse("::1")!!)

        /** Before start-up and without the property: only a proxy on the same host (loopback). */
        val LOOPBACK_ONLY = TrustedProxies(LOOPBACK)

        fun parse(
            raw: String?,
            gateways: NetworkGateways = NetworkGateways.NONE,
            onInvalid: (String) -> Unit = {},
        ): TrustedProxies =
            TrustedProxies(
                LOOPBACK + names(raw).mapNotNull { entry ->
                    when {
                        entry.equals(GATEWAY_KEYWORD, ignoreCase = true) ->
                            gateways.default?.let { IpRange.parse(it.hostAddress) }
                        else -> IpRange.parse(entry) ?: run { onInvalid(entry); null }
                    }
                },
                gateways.all,
            )

        private fun names(raw: String?): List<String> =
            raw.orEmpty().split(',', ';', ' ', '\n', '\t').map { it.trim() }.filter { it.isNotEmpty() }
    }
}
