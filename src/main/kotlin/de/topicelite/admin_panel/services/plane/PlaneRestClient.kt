package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.utils.connectionManagerWithConnectTimeout
import org.apache.hc.client5.http.config.RequestConfig
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.core5.util.Timeout
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory
import org.springframework.web.client.RestClient

private const val CONNECT_TIMEOUT_SECONDS = 3L
private const val RESPONSE_TIMEOUT_SECONDS = 10L

/**
 * HTTP-Client für Plane und den Discord-Login-Zusatz. ⚠️ Bodies immer als selbst serialisierten
 * JSON-String senden, nie als `Map`
 */
internal fun planeRestClient(): RestClient = RestClient.builder()
    .requestFactory(
        HttpComponentsClientHttpRequestFactory(
            HttpClients.custom()
                .setConnectionManager(connectionManagerWithConnectTimeout(Timeout.ofSeconds(CONNECT_TIMEOUT_SECONDS)))
                .setDefaultRequestConfig(
                    RequestConfig.custom()
                        .setResponseTimeout(Timeout.ofSeconds(RESPONSE_TIMEOUT_SECONDS))
                        .build()
                )
                .build()
        )
    )
    .build()
