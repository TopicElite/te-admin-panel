package de.topicelite.admin_panel.utils

import de.topicelite.admin_panel.security.TrustedProxies
import jakarta.servlet.ServletRequest
import jakarta.servlet.ServletRequestWrapper
import jakarta.servlet.http.HttpServletRequest

/**
 * Real source IP of a request. Because of `forward-headers-strategy=framework`, `request.remoteAddr` is the
 * LEFT X-Forwarded-For/Forwarded entry, which the client controls. So this takes the TCP peer of the container
 * request; if it is a trusted proxy ([TrustedProxies]: loopback plus `panel.trusted-proxies`), the entry this
 * proxy appends on the RIGHT of X-Forwarded-For counts (nginx `$proxy_add_x_forwarded_for`). If that is a
 * trusted proxy again (chain), it moves one entry further left, up to the first address that is not a proxy
 * of this installation.
 *
 * Used for IP checks, rate limits per address, the lockout after wrong setup codes and audit logging.
 */
object ClientAddress {
    @Volatile
    private var trusted: TrustedProxies = TrustedProxies.LOOPBACK_ONLY

    fun of(request: HttpServletRequest): String {
        // ForwardedHeaderFilter and Spring Session wrap the request; unwrap down to the container's
        var inner: ServletRequest = request
        while (inner is ServletRequestWrapper) inner = inner.request
        val forwardedFor = (inner as? HttpServletRequest)?.getHeaders("X-Forwarded-For")?.toList().orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return resolve(inner.remoteAddr, forwardedFor)
    }

    /**
     * From the right: as long as the current address is a trusted proxy, the entry before it counts. The
     * gateway of the own container counts only as the direct peer, never as an entry from the header
     * ([TrustedProxies.containsForwarded]).
     */
    fun resolve(peer: String, forwardedFor: List<String>): String {
        var address = peer
        var direct = true
        for (entry in forwardedFor.asReversed()) {
            val proxy = if (direct) trusted.contains(address) else trusted.containsForwarded(address)
            if (!proxy) break
            address = entry
            direct = false
        }
        return address
    }

    /** Sets the list at start (`TrustedProxies.Installer`); tests reset it to `LOOPBACK_ONLY` afterwards. */
    fun install(proxies: TrustedProxies) {
        trusted = proxies
    }
}
