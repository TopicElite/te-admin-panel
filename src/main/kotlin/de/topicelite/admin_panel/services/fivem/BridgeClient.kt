package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.BridgeConnection
import de.topicelite.admin_panel.services.settings.FiveMApiSettingsService
import de.topicelite.admin_panel.utils.connectionManagerWithConnectTimeout
import org.apache.hc.client5.http.config.RequestConfig
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.core5.util.Timeout
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClient
import java.net.ConnectException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Transport to the main server's `te_bridge` for [FiveMApiService]: signed GET requests with query parameters.
 *
 * All routes are GET because FiveM's `SetHttpHandler` does not reliably deliver `request.body`, so JSON travels
 * as a query parameter too. Every request carries the signature of the bridge key ([BridgeSigningInterceptor]),
 * never the key itself.
 */
internal class BridgeClient(private val settings: FiveMApiSettingsService) {

    private val restClient = RestClient.builder()
        .requestFactory(HttpComponentsClientHttpRequestFactory(
            HttpClients.custom()
                .setConnectionReuseStrategy { _, _, _ -> false }
                .setConnectionManager(connectionManagerWithConnectTimeout(CONNECT_TIMEOUT))
                .setDefaultRequestConfig(
                    RequestConfig.custom()
                        .setResponseTimeout(RESPONSE_TIMEOUT)
                        .build()
                )
                .build()
        ))
        .requestInterceptor(BridgeSigningInterceptor {
            settings.getEffectiveConfig().let { BridgeConnection(it.bridgeUrl, it.apiKey) }
        })
        .build()

    /**
     * Sends the request; errors surface as `RestClientException` while reading the response.
     * Without bridge address or key (server with game database only) nothing is sent: that is a
     * `RestClientException` as well, counted like a failed connect. Signing without a key would otherwise throw an
     * `IllegalArgumentException` that no caller catches (error 500).
     */
    fun get(path: String, params: Map<String, Any?> = emptyMap()): RestClient.ResponseSpec {
        notSetUp(settings.getEffectiveConfig().let { BridgeConnection(it.bridgeUrl, it.apiKey) })?.let { throw it }
        return restClient.get()
            .uri(uri(path, params))
            .headers { it.addAll(headers()) }
            .retrieve()
    }

    /** Fully encoded [URI]: Spring does not encode a `java.net.URI` again. `null` values are dropped. */
    private fun uri(path: String, params: Map<String, Any?>): URI {
        val baseUrl = settings.getEffectiveConfig().bridgeUrl
        val query = queryString(params)
        return URI.create(if (query.isEmpty()) "$baseUrl$path" else "$baseUrl$path?$query")
    }

    private fun headers() = HttpHeaders().apply {
        contentType = MediaType.APPLICATION_JSON
        set("Connection", "close")
    }

    companion object {
        private val CONNECT_TIMEOUT: Timeout = Timeout.ofSeconds(5)
        private val RESPONSE_TIMEOUT: Timeout = Timeout.ofSeconds(10)

        /**
         * `null` when [bridge] has address and key; otherwise the exception for [get]. Its cause is a
         * [ConnectException] so that [BridgeReplies.isConnectFailure] treats it as "certainly not sent".
         */
        fun notSetUp(bridge: BridgeConnection): ResourceAccessException? {
            val missing = listOfNotNull("address".takeIf { bridge.url.isBlank() }, "key".takeIf { bridge.key.isBlank() })
            if (missing.isEmpty()) return null
            val message = "te_bridge of the main server is not set up (missing: ${missing.joinToString()})"
            return ResourceAccessException(message, ConnectException(message))
        }

        /** Percent-encoded query without `null` values, in map order. */
        fun queryString(params: Map<String, Any?>): String {
            val utf8 = StandardCharsets.UTF_8
            return params.entries
                .filter { it.value != null }
                .joinToString("&") { (key, value) ->
                    "${URLEncoder.encode(key, utf8)}=${URLEncoder.encode(value.toString(), utf8)}"
                }
        }
    }
}
