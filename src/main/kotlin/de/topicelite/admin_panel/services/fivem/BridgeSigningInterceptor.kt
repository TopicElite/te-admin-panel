package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.BridgeConnection
import org.springframework.http.HttpRequest
import org.springframework.http.client.ClientHttpRequestExecution
import org.springframework.http.client.ClientHttpRequestInterceptor
import org.springframework.http.client.ClientHttpResponse
import java.net.URI
import java.time.Instant

/**
 * Signs every request of a RestClient to te_bridge ([BridgeSignature]). The signed path is the raw
 * path with query after the bridge address (`http://host:30120/te_bridge` + `/v1/...`), exactly what
 * FiveM hands to the handler of the resource.
 */
class BridgeSigningInterceptor(private val connection: () -> BridgeConnection) : ClientHttpRequestInterceptor {

    override fun intercept(request: HttpRequest, body: ByteArray, execution: ClientHttpRequestExecution): ClientHttpResponse {
        val bridge = connection()
        val basePath = runCatching { URI(bridge.url).rawPath }.getOrNull().orEmpty().trimEnd('/')
        val path = request.uri.rawPath.orEmpty().removePrefix(basePath)
        val pathWithQuery = request.uri.rawQuery?.let { "$path?$it" } ?: path
        BridgeSignature.headers(bridge.key, request.method.name(), pathWithQuery, body, Instant.now().epochSecond)
            .forEach { (name, value) -> request.headers.set(name, value) }
        return execution.execute(request, body)
    }
}
