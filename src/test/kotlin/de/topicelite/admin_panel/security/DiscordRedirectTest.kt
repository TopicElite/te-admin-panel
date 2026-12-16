package de.topicelite.admin_panel.security

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.setup.SettingsClientRegistrationRepository
import de.topicelite.admin_panel.sso.LoginProviderRegistrations
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Discord login returns to `panel.base-url`, not to whatever host the request names (`docs/security.md`). */
class DiscordRedirectTest {

    @Test
    fun `the registration uses panel base-url and falls back to the request only without it`() {
        assertEquals("https://panel.example.com/login/oauth2/code/{registrationId}",
            SettingsClientRegistrationRepository.discord("1", "s", "https://panel.example.com/").redirectUri)
        assertEquals("{baseUrl}/login/oauth2/code/{registrationId}",
            SettingsClientRegistrationRepository.discord("1", "s", " ").redirectUri)
    }

    @Test
    fun `the setup page shows the address Discord will really be sent to`() {
        val configured = repository("https://panel.example.com")
        assertTrue(configured.hasPanelBaseUrl())
        assertEquals("https://panel.example.com/login/oauth2/code/discord", configured.discordRedirectUri("http://evil.example:8080"))

        val unset = repository("")
        assertFalse(unset.hasPanelBaseUrl())
        assertEquals("http://localhost:8080/login/oauth2/code/discord", unset.discordRedirectUri("http://localhost:8080/"))
    }

    private fun repository(baseUrl: String) = SettingsClientRegistrationRepository(
        mock(SettingsService::class.java),
        mock(LoginProviderRegistrations::class.java),
        MainConfig().apply { domain = baseUrl },
    )
}
