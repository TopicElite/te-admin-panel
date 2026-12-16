package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.SecretCipher
import de.topicelite.admin_panel.settings.SecretDecryptionException
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.security.oauth2.client.registration.ClientRegistrations
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.ClientAuthenticationMethod
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** A provider was created, changed or deleted. Carries no secrets. */
data class LoginProviderChangedEvent(val registrationId: RegistrationId)

data class LoginButton(val registrationId: String, val name: String)

/**
 * Spring Security registrations of the providers in `login_provider`, built on demand and cached until
 * the provider changes. OIDC reads the discovery document; a failure is kept for a minute and shown on
 * the provider page, so a provider that is down does not slow every login page.
 *
 * Security: only enabled providers with a known registration ID are found; the redirect URI comes
 * from `panel.base-url`, not from the request; state, nonce (OIDC) and PKCE are Spring Security's.
 */
@Component
class LoginProviderRegistrations(
    private val providers: LoginProviderRepository,
    private val cipher: SecretCipher,
    private val discovery: OidcDiscovery,
    private val mainConfig: MainConfig,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Result of building one provider; exactly one of [registration] and [error] (for the owner, in the page's language) is set. */
    data class Built(val registration: ClientRegistration?, val error: UiMessage?, val at: Instant = Instant.now())

    private val cache = ConcurrentHashMap<String, Built>()

    /** Registration of an enabled provider, `null` for unknown, disabled or broken ones. */
    fun registration(registrationId: RegistrationId): ClientRegistration? =
        providers.findByRegistrationId(registrationId.value)?.takeIf { it.enabled }?.let { state(it).registration }

    /** Registrations of all enabled providers that work. */
    fun all(): List<ClientRegistration> = enabled().mapNotNull { state(it).registration }

    /** Buttons of the login page: enabled providers that work, in their order. */
    fun buttons(): List<LoginButton> = enabled().filter { state(it).registration != null }.map { LoginButton(it.registrationId, it.name) }

    /** Built or failed state, from the cache while it is fresh. */
    fun state(provider: LoginProvider): Built {
        cache[provider.registrationId]?.takeIf { it.isFresh() }?.let { return it }
        val built = buildOrExplain(provider)
        cache[provider.registrationId] = built
        return built
    }

    @EventListener
    fun onChanged(event: LoginProviderChangedEvent) {
        cache.remove(event.registrationId.value)
    }

    /** Builds the registration; throws [LoginProviderException] or [IllegalArgumentException]. */
    fun build(provider: LoginProvider): ClientRegistration {
        val secret = secretOf(provider)
        val builder = when (provider.kind) {
            LoginProviderKind.OIDC -> oidcBuilder(provider)
            LoginProviderKind.OAUTH2 -> oauth2Builder(provider)
        }
        val registration = builder
            .registrationId(provider.registrationId)
            .clientId(provider.clientId)
            .clientSecret(secret.orEmpty())
            .redirectUri(redirectUri())
            .scope(provider.scopeSet)
            .clientName(provider.name)
            .clientSettings(ClientRegistration.ClientSettings.builder().requireProofKey(provider.pkce).build())
        if (secret == null) {
            // Public client: Spring Security always adds PKCE
            registration.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
        }
        val built = registration.build()
        return if (secret != null) withSecretAuthentication(built) else built
    }

    /** Path the provider redirects back to, after `panel.base-url`. */
    fun redirectUriOf(registrationId: String): String = redirectUri().replace("{registrationId}", registrationId)

    /** A working registration stays until the provider changes; a failure is tried again after [FAILURE_TTL]. */
    private fun Built.isFresh(): Boolean = error == null || at.plus(FAILURE_TTL).isAfter(Instant.now())

    private fun buildOrExplain(provider: LoginProvider): Built =
        try {
            Built(build(provider), null)
        } catch (e: LoginProviderException) {
            log.warn("Login provider {} not usable: {}", provider.registrationId, e.message)
            Built(null, e.problem)
        } catch (e: IllegalArgumentException) {
            log.warn("Login provider {} not usable: {}", provider.registrationId, e.message)
            Built(null, UiMessage("login-provider.error.invalid", e.message?.take(MAX_REASON).orEmpty()))
        }

    private fun oauth2Builder(provider: LoginProvider): ClientRegistration.Builder =
        ClientRegistration.withRegistrationId(provider.registrationId)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .authorizationUri(provider.authorizationUri.orEmpty())
            .tokenUri(provider.tokenUri.orEmpty())
            .userInfoUri(provider.userInfoUri.orEmpty())
            .userNameAttributeName(ClaimPath.topLevelKey(provider.subjectClaim))
            // Many OAuth2-only providers (GitHub, Twitch) expect the secret in the body
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)

    /** A client with a secret has to authenticate, even where the discovery document chose `none`. */
    private fun withSecretAuthentication(built: ClientRegistration): ClientRegistration =
        if (built.clientAuthenticationMethod == ClientAuthenticationMethod.NONE) {
            ClientRegistration.withClientRegistration(built).clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC).build()
        } else {
            built
        }

    private fun oidcBuilder(provider: LoginProvider): ClientRegistration.Builder {
        val expected = provider.issuerUri?.trimEnd('/') ?: throw LoginProviderException(UiMessage("login-provider.problem.missing", UiMessage("login-provider.field.issuer")), "Issuer URL missing")
        val metadata = discovery.fetch(OidcDiscovery.locationOf(provider))
        val issuer = metadata["issuer"] as? String
        if (issuer?.trimEnd('/') != expected) {
            throw LoginProviderException(
                UiMessage("login-provider.error.issuer-mismatch", issuer ?: "–", expected),
                "Discovery document names issuer ${issuer ?: "-"}, configured is $expected",
            )
        }
        return try {
            ClientRegistrations.fromOidcConfiguration(metadata)
        } catch (e: IllegalArgumentException) {
            val reason = e.message?.take(MAX_REASON).orEmpty()
            throw LoginProviderException(UiMessage("login-provider.error.discovery-incomplete", reason), "Discovery document incomplete: $reason")
        }
    }

    private fun secretOf(provider: LoginProvider): String? {
        val stored = provider.clientSecretCipher?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            cipher.decrypt(stored)
        } catch (e: SecretDecryptionException) {
            throw LoginProviderException(UiMessage("login-provider.error.secret-unreadable"), "Client secret not decryptable (panel.secret-key changed?)")
        }
    }

    private fun redirectUri(): String = redirectTemplate(mainConfig.domain)

    private fun enabled(): List<LoginProvider> = providers.findAllByOrderBySortOrderAscIdAsc().filter { it.enabled }

    companion object {
        const val REDIRECT_PATH = "/login/oauth2/code/{registrationId}"

        /**
         * Redirect URI of a provider: after `panel.base-url`, so a forged `Host` or `X-Forwarded-Host` cannot
         * steer the code elsewhere; while it is empty Spring's `{baseUrl}` from the request (first setup).
         */
        fun redirectTemplate(panelBaseUrl: String): String =
            panelBaseUrl.trim().trimEnd('/').ifEmpty { "{baseUrl}" } + REDIRECT_PATH
        private val FAILURE_TTL: Duration = Duration.ofMinutes(1)
        private const val MAX_REASON = 200
    }
}
