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
 * Transport zu `te_bridge` des Hauptservers für [FiveMApiService]: signierte GET-Anfragen mit
 * Query-Parametern.
 *
 * Alle Routen sind GET, weil `request.body` in FiveMs `SetHttpHandler` nicht zuverlässig ankommt;
 * auch JSON reist deshalb als Query-Parameter. Jede Anfrage trägt die Signatur des Bridge-Schlüssels
 * ([BridgeSigningInterceptor]), nie den Schlüssel selbst.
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
     * Schickt die Anfrage ab; Fehler kommen als `RestClientException` aus dem Lesen der Antwort.
     * Ohne Adresse oder Schlüssel der Bridge (Server nur mit Game-DB) geht nichts raus: dann ebenfalls
     * eine `RestClientException`, die wie ein gescheiterter Verbindungsaufbau zählt. Die Signatur ohne
     * Schlüssel würfe sonst eine `IllegalArgumentException`, die kein Aufrufer fängt (Fehler 500).
     */
    fun get(path: String, params: Map<String, Any?> = emptyMap()): RestClient.ResponseSpec {
        notSetUp(settings.getEffectiveConfig().let { BridgeConnection(it.bridgeUrl, it.apiKey) })?.let { throw it }
        return restClient.get()
            .uri(uri(path, params))
            .headers { it.addAll(headers()) }
            .retrieve()
    }

    /**
     * Fertig kodierte [URI] — Spring kodiert eine `java.net.URI` nicht noch einmal. `null`-Werte
     * fallen weg.
     */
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
         * `null`, wenn [bridge] Adresse und Schlüssel hat; sonst die Ausnahme für [get]. Die Ursache ist eine
         * [ConnectException], damit [BridgeReplies.isConnectFailure] sie als „sicher nicht gesendet“ erkennt.
         */
        fun notSetUp(bridge: BridgeConnection): ResourceAccessException? {
            val missing = listOfNotNull("address".takeIf { bridge.url.isBlank() }, "key".takeIf { bridge.key.isBlank() })
            if (missing.isEmpty()) return null
            val message = "te_bridge of the main server is not set up (missing: ${missing.joinToString()})"
            return ResourceAccessException(message, ConnectException(message))
        }

        /** Percent-kodierte Query ohne `null`-Werte, in der Reihenfolge der Map. */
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
