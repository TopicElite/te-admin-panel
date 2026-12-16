package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.net.http.HttpClient
import java.time.Duration

/** Reads the OpenID discovery document of a provider. An interface so tests can hand in a document. */
fun interface OidcDiscovery {
    /** Throws [LoginProviderException] with a readable reason. */
    fun fetch(location: String): Map<String, Any>

    companion object {
        const val WELL_KNOWN_PATH = "/.well-known/openid-configuration"

        /** The discovery address of [provider]: its own, or the well-known path below the issuer. */
        fun locationOf(provider: LoginProvider): String =
            provider.discoveryUri ?: (provider.issuerUri.orEmpty().trimEnd('/') + WELL_KNOWN_PATH)
    }
}

/** A provider cannot be turned into a working registration; [problem] is shown to the owner, [message] (English) goes to the log. */
class LoginProviderException(val problem: UiMessage, message: String) : RuntimeException(message)

/** Plain HTTP GET with short timeouts and without following redirects. */
@Component
class HttpOidcDiscovery : OidcDiscovery {

    private val client: RestClient = RestClient.builder()
        .requestFactory(
            JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build()
            ).apply { setReadTimeout(TIMEOUT) }
        )
        .build()

    override fun fetch(location: String): Map<String, Any> = try {
        client.get().uri(location).accept(MediaType.APPLICATION_JSON).retrieve()
            .body(object : ParameterizedTypeReference<Map<String, Any>>() {})
            ?: throw LoginProviderException(UiMessage("login-provider.error.discovery-empty", location), "Discovery document at $location is empty")
    } catch (e: RestClientException) {
        val reason = e.message?.take(MAX_REASON).orEmpty()
        throw LoginProviderException(UiMessage("login-provider.error.discovery-unreadable", location, reason), "Discovery document at $location not readable: $reason")
    }

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(5)
        const val MAX_REASON = 200
    }
}
