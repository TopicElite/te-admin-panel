package de.topicelite.admin_panel.setup

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.settings.LoginSettings
import de.topicelite.admin_panel.settings.SettingChangedEvent
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.sso.LoginProviderRegistrations
import de.topicelite.admin_panel.sso.RegistrationId
import org.springframework.context.event.EventListener
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.stereotype.Component

/**
 * OAuth2 login providers built from the settings (tab "Anmeldung") instead of `application.properties`:
 * Discord from `login.discord.*`, further OIDC/OAuth2 providers from `login_provider`
 * ([LoginProviderRegistrations]). The Discord registration is rebuilt after a [SettingChangedEvent] of a
 * `login.*` key, so a new client ID or secret applies to the next login without a restart.
 *
 * Discord, like every provider, redirects back to `panel.base-url`; only while it is empty (first setup) the
 * address comes from the request ([LoginProviderRegistrations.redirectTemplate], `docs/security.md`).
 *
 * No Discord login configured = setup mode ([SetupService]); the other providers cannot replace it,
 * because every account needs a linked Discord ID. Docs: `docs/owner-and-permissions.md`, `docs/login-providers.md`.
 */
@Component
class SettingsClientRegistrationRepository(
    private val settings: SettingsService,
    private val providers: LoginProviderRegistrations,
    private val mainConfig: MainConfig,
) : ClientRegistrationRepository, Iterable<ClientRegistration> {

    @Volatile
    private var discord: Cached? = null

    private data class Cached(val registration: ClientRegistration?)

    override fun findByRegistrationId(registrationId: String): ClientRegistration? =
        if (registrationId == DISCORD) discordRegistration() else RegistrationId.orNull(registrationId)?.let(providers::registration)

    override fun iterator(): Iterator<ClientRegistration> = (listOfNotNull(discordRegistration()) + providers.all()).iterator()

    /** The Discord login is complete; without it nobody can log in, not even through another provider. */
    fun isConfigured(): Boolean = discordRegistration() != null

    /** Address to enter at Discord: from `panel.base-url`, without it from [requestBase] (scheme, host, port, context path). */
    fun discordRedirectUri(requestBase: String): String =
        LoginProviderRegistrations.redirectTemplate(mainConfig.domain)
            .replace("{baseUrl}", requestBase.trimEnd('/'))
            .replace("{registrationId}", DISCORD)

    /** `panel.base-url` is set; without it the redirect URI follows the request's host. */
    fun hasPanelBaseUrl(): Boolean = mainConfig.domain.isNotBlank()

    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (event.key.startsWith(LOGIN_PREFIX)) discord = null
    }

    private fun discordRegistration(): ClientRegistration? {
        discord?.let { return it.registration }
        val built = buildDiscord()
        discord = Cached(built)
        return built
    }

    private fun buildDiscord(): ClientRegistration? {
        val clientId = settings.text(LoginSettings.DISCORD_CLIENT_ID).trim()
        val clientSecret = settings.text(LoginSettings.DISCORD_CLIENT_SECRET).trim()
        if (clientId.isEmpty() || clientSecret.isEmpty()) return null
        return discord(clientId, clientSecret, mainConfig.domain)
    }

    companion object {
        const val DISCORD = "discord"
        private const val LOGIN_PREFIX = "login."


        fun discord(clientId: String, clientSecret: String, panelBaseUrl: String = ""): ClientRegistration =
            ClientRegistration.withRegistrationId(DISCORD)
                .clientId(clientId)
                .clientSecret(clientSecret)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(LoginProviderRegistrations.redirectTemplate(panelBaseUrl))
                .scope("identify", "guilds")
                .authorizationUri("https://discord.com/api/oauth2/authorize")
                .tokenUri("https://discord.com/api/oauth2/token")
                .userInfoUri("https://discord.com/api/users/@me")
                .userNameAttributeName("id")
                .clientName("Discord")
                .build()
    }
}
