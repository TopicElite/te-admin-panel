package de.topicelite.admin_panel.utils

import de.topicelite.admin_panel.security.TrustedProxies
import jakarta.servlet.ServletRequest
import jakarta.servlet.ServletRequestWrapper
import jakarta.servlet.http.HttpServletRequest

/**
 * Echte Quell-IP eines Requests. `request.remoteAddr` ist wegen `forward-headers-strategy=framework` der
 * LINKE X-Forwarded-For-/Forwarded-Eintrag — den bestimmt der Client. Deshalb der TCP-Peer aus dem
 * Container-Request; ist er ein vertrauenswürdiger Proxy ([TrustedProxies]: Loopback plus
 * `panel.trusted-proxies`), zählt der Eintrag, den dieser Proxy RECHTS an X-Forwarded-For anhängt
 * (nginx `$proxy_add_x_forwarded_for`). Ist auch der wieder ein vertrauenswürdiger Proxy (Kette), geht es
 * einen Eintrag weiter nach links — bis zur ersten Adresse, die kein Proxy der eigenen Installation ist.
 *
 * Genutzt von `FiveMApiKeyFilterService` (IP-Prüfung), `ApiTokenAuthenticationFilter` (Protokoll),
 * `PublicRateLimitFilter` (Limits je Adresse), `SetupController` (Sperre nach falschen Einrichtungs-Codes)
 * und den Security-Handlern (Protokoll).
 */
object ClientAddress {
    @Volatile
    private var trusted: TrustedProxies = TrustedProxies.LOOPBACK_ONLY

    fun of(request: HttpServletRequest): String {
        // ForwardedHeaderFilter und Spring Session wickeln den Request ein — bis zum Container auspacken
        var inner: ServletRequest = request
        while (inner is ServletRequestWrapper) inner = inner.request
        val forwardedFor = (inner as? HttpServletRequest)?.getHeaders("X-Forwarded-For")?.toList().orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return resolve(inner.remoteAddr, forwardedFor)
    }

    /**
     * Von rechts: solange die bisherige Adresse ein vertrauenswürdiger Proxy ist, zählt der Eintrag davor. Das
     * Gateway des eigenen Containers gilt nur als direkter Peer, nie als Eintrag aus dem Header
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

    /** Setzt die Liste beim Start (`TrustedProxies.Installer`); Tests setzen danach `LOOPBACK_ONLY` zurück. */
    fun install(proxies: TrustedProxies) {
        trusted = proxies
    }
}
