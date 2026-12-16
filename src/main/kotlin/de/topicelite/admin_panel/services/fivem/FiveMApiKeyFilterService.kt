package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.serverKey
import de.topicelite.admin_panel.security.PublicRateLimits
import de.topicelite.admin_panel.utils.ClientAddress
import jakarta.servlet.Filter
import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.ServletRequest
import jakarta.servlet.ServletResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.core.annotation.Order
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.OrRequestMatcher
import org.springframework.security.web.util.matcher.RequestMatcher
import org.springframework.stereotype.Component
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.time.Instant

/**
 * Admits requests of te_bridge to `/api/fivem/…` and `/api/internal/…`.
 *
 * A request counts when it carries a valid signature ([BridgeSignature]) made with the bridge key of a
 * configured server, is no replay ([BridgeReplayGuard]) and comes from the host of that server's bridge
 * address or one of its allowed senders ([BridgeOrigin]). Only the main server is admitted for now: the
 * panel does not yet keep the game data of several servers apart, a valid request of another server is
 * refused with a clear log line. Every refusal of a signed request and every admitted request is noted in
 * [BridgeRefusals], so the server page shows the refused address without the log (Docker, NAT, proxy).
 * Freshness is checked before the address: a captured request replayed from elsewhere must not show up as
 * an address to allow.
 * Failed requests (no or wrong signature, wrong address, replay) count per address ([PublicRateLimits]);
 * too many answer 429 before any check, so nobody can make the panel compute signatures without end.
 *
 * Runs before Spring Security (-101 < -100) and recognises the paths with the same matcher ([API_PATHS])
 * SecurityConfig grants access with; only requests marked with [VERIFIED_ATTRIBUTE] get through there.
 * Never compare the raw request URI: "/api/%66ivem/..." or X-Forwarded-Prefix would let the filter step
 * aside while Security and MVC still serve the decoded path.
 */
@Component
@Order(-101)
class FiveMApiKeyFilterService(
    private val primary: PrimaryServer,
    private val servers: GameServerService,
    private val connections: GameServerConnections,
    private val replayGuard: BridgeReplayGuard,
    private val rateLimits: PublicRateLimits,
    private val refusals: BridgeRefusals,
) : Filter {

    private val log = LoggerFactory.getLogger(FiveMApiKeyFilterService::class.java)

    companion object {
        /** Request attribute: signature and origin were checked. SecurityConfig admits API_PATHS only with it. */
        const val VERIFIED_ATTRIBUTE = "de.topicelite.admin_panel.fivemApiVerified"

        /** Request attribute: key of the game server whose bridge sent the request. */
        const val SERVER_ATTRIBUTE = "de.topicelite.admin_panel.fivemApiServer"

        /** Largest body read for the signature (report screenshots are the largest, well below). */
        const val MAX_BODY_BYTES = 32 * 1024 * 1024

        private const val HTTP_TOO_MANY_REQUESTS = 429

        // Decoded path inside the application -- the same matching as Spring Security and MVC
        val API_PATHS: RequestMatcher = OrRequestMatcher(
            PathPatternRequestMatcher.pathPattern("/api/fivem/**"),
            PathPatternRequestMatcher.pathPattern("/api/internal/**"),
        )
    }

    override fun doFilter(request: ServletRequest, response: ServletResponse, chain: FilterChain) {
        val httpRequest = request as HttpServletRequest
        val httpResponse = response as HttpServletResponse

        if (!API_PATHS.matches(httpRequest)) {
            chain.doFilter(request, response)
            return
        }

        val remoteAddr = ClientAddress.of(httpRequest)
        rateLimits.bridgeBlockedFor(remoteAddr)?.let { retryAfter ->
            httpResponse.setHeader("Retry-After", retryAfter.toString())
            reject(httpResponse, Refusal.TOO_MANY_REQUESTS)
            return
        }

        val body = readBody(httpRequest) ?: return reject(httpResponse, Refusal.TOO_LARGE)
        when (val verdict = verify(httpRequest, body, remoteAddr)) {
            is Verdict.Refused -> {
                if (verdict.refusal.countsAsFailure) rateLimits.bridgeFailure(remoteAddr)
                reject(httpResponse, verdict.refusal)
            }
            is Verdict.Admitted -> {
                val wrapped = CachedBodyRequest(httpRequest, body)
                wrapped.setAttribute(VERIFIED_ATTRIBUTE, true)
                wrapped.setAttribute(SERVER_ATTRIBUTE, verdict.server.key)
                refusals.admitted(verdict.server.key, remoteAddr)
                chain.doFilter(wrapped, response)
            }
        }
    }

    /** The body, at most [MAX_BODY_BYTES]; `null` when it is larger (by header or by what arrives). */
    private fun readBody(request: HttpServletRequest): ByteArray? {
        if (request.contentLengthLong > MAX_BODY_BYTES) return null
        return request.inputStream.readNBytes(MAX_BODY_BYTES + 1).takeIf { it.size <= MAX_BODY_BYTES }
    }

    /** Signature, freshness, origin and main server, in this order. */
    private fun verify(request: HttpServletRequest, body: ByteArray, remoteAddr: String): Verdict {
        val signed = SignedRequest.of(request, body) ?: return Verdict.Refused(Refusal.UNSIGNED)

        val server = signingServer(signed)
        if (server == null) {
            log.warn("Bridge request {} from {} with a signature of no configured server (wrong te_bridge_key?)", signed.pathWithQuery, remoteAddr)
            refusals.refusedUnknownKey(remoteAddr, signed.pathWithQuery)
            return Verdict.Refused(Refusal.UNSIGNED)
        }
        val refused = { refusal: Refusal, reason: BridgeRefusalReason ->
            refusals.refused(server.key, remoteAddr, reason, signed.pathWithQuery)
            Verdict.Refused(refusal)
        }

        when (replayGuard.check(server.serverKey, signed.timestamp, signed.nonce, Instant.now().epochSecond)) {
            BridgeReplayGuard.Verdict.CLOCK_SKEW -> {
                log.warn("Bridge request of server {} refused: clock off by {} s", server.key, Instant.now().epochSecond - signed.timestamp)
                return refused(Refusal.CLOCK_SKEW, BridgeRefusalReason.CLOCK_SKEW)
            }
            BridgeReplayGuard.Verdict.REPLAY -> {
                log.warn("Bridge request of server {} from {} refused: nonce used twice (replay)", server.key, remoteAddr)
                return refused(Refusal.REPLAY, BridgeRefusalReason.REPLAY)
            }
            BridgeReplayGuard.Verdict.FRESH -> Unit
        }

        val origin = BridgeOrigin.of(connections.bridge(server).url, server.bridgeAllowedSources)
        if (!origin.allows(remoteAddr)) {
            log.warn(
                "Bridge request of server {} refused: sender {} is neither the bridge host nor an allowed sender ({}). " +
                    "Panel in Docker or behind NAT/proxy: allow the sender on the server page (docs/bridge.md)",
                server.key, remoteAddr, origin,
            )
            return refused(Refusal.ORIGIN, BridgeRefusalReason.ORIGIN)
        }

        if (!server.primaryServer) {
            // Expected for a test server, whose bridge keeps reporting: said once, not for every report
            if (refusals.lastRefusal(server.key)?.reason != BridgeRefusalReason.NOT_MAIN_SERVER) {
                log.info("Bridge reports of server {} are not taken: only the main server's bridge reports to the panel so far", server.key)
            }
            return refused(Refusal.NOT_MAIN_SERVER, BridgeRefusalReason.NOT_MAIN_SERVER)
        }
        return Verdict.Admitted(server)
    }

    private sealed interface Verdict {
        data class Admitted(val server: GameServer) : Verdict
        data class Refused(val refusal: Refusal) : Verdict
    }

    /**
     * Answers of the filter. [countsAsFailure]: counts towards the rate limit of the address. A wrong
     * clock, a refused sender address and a valid request of another server do not: each carries a valid
     * signature, so they are setup questions, not guesses (and the bridge repeats a refused report until the
     * address is allowed, which would otherwise block it for a minute after the fix).
     */
    private enum class Refusal(val status: Int, val message: String, val code: String, val countsAsFailure: Boolean) {
        TOO_MANY_REQUESTS(HTTP_TOO_MANY_REQUESTS, "Too many failed requests", "TOO_MANY_REQUESTS", false),
        TOO_LARGE(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "Body too large", "TOO_LARGE", false),
        UNSIGNED(HttpServletResponse.SC_UNAUTHORIZED, "Missing or invalid signature", "UNAUTHORIZED", true),
        ORIGIN(HttpServletResponse.SC_FORBIDDEN, "Request origin not allowed", "FORBIDDEN", false),
        CLOCK_SKEW(HttpServletResponse.SC_UNAUTHORIZED, "Timestamp outside the allowed window", "CLOCK_SKEW", false),
        REPLAY(HttpServletResponse.SC_UNAUTHORIZED, "Request already seen", "REPLAY", true),
        NOT_MAIN_SERVER(HttpServletResponse.SC_FORBIDDEN, "Only the main server may report", "NOT_MAIN_SERVER", false),
    }

    /** The server whose bridge key produced the signature: the main server first, the others only to name them in the log. */
    private fun signingServer(signed: SignedRequest): GameServer? {
        val main = primary.main()
        if (main != null && signed.isSignedWith(connections.bridge(main).key)) return main
        return servers.all().firstOrNull { it.id != main?.id && signed.isSignedWith(connections.bridge(it).key) }
    }

    private fun reject(response: HttpServletResponse, refusal: Refusal) {
        response.status = refusal.status
        response.contentType = "application/json"
        response.writer.write("""{"error": "${refusal.message}", "code": "${refusal.code}"}""")
    }

    /** The parts of a request that the signature covers. */
    private class SignedRequest(
        val method: String,
        val pathWithQuery: String,
        val timestamp: Long,
        val nonce: String,
        val signature: String,
        val bodyHash: String,
    ) {
        fun isSignedWith(key: String): Boolean =
            key.isNotBlank() && BridgeSignature.matches(BridgeSignature.sign(key, method, pathWithQuery, timestamp, nonce, bodyHash), signature)

        companion object {
            fun of(request: HttpServletRequest, body: ByteArray): SignedRequest? {
                val timestamp = request.getHeader(BridgeSignature.TIMESTAMP_HEADER)?.toLongOrNull() ?: return null
                val nonce = request.getHeader(BridgeSignature.NONCE_HEADER)?.takeIf(BridgeSignature::isValidNonce) ?: return null
                val signature = request.getHeader(BridgeSignature.SIGNATURE_HEADER) ?: return null
                // Raw path as sent (not decoded), relative to the panel: what te_bridge appended to te_bridge_url
                val path = request.requestURI.removePrefix(request.contextPath.orEmpty())
                val pathWithQuery = request.queryString?.let { "$path?$it" } ?: path
                return SignedRequest(request.method, pathWithQuery, timestamp, nonce, signature, BridgeSignature.bodyHash(body))
            }
        }
    }

    /** Serves the body that was read for the signature to everything after this filter. */
    private class CachedBodyRequest(request: HttpServletRequest, private val body: ByteArray) : HttpServletRequestWrapper(request) {
        override fun getInputStream(): ServletInputStream {
            val source = ByteArrayInputStream(body)
            return object : ServletInputStream() {
                override fun read(): Int = source.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int = source.read(b, off, len)
                override fun isFinished(): Boolean = source.available() == 0
                override fun isReady(): Boolean = true
                override fun setReadListener(listener: ReadListener?) = throw UnsupportedOperationException()
            }
        }

        override fun getReader(): BufferedReader =
            BufferedReader(InputStreamReader(ByteArrayInputStream(body), characterEncoding ?: Charsets.UTF_8.name()))

        override fun getContentLength(): Int = body.size

        override fun getContentLengthLong(): Long = body.size.toLong()
    }
}
