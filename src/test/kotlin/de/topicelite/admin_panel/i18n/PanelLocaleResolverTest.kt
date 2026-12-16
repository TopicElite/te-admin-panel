package de.topicelite.admin_panel.i18n

import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpSession
import org.springframework.security.core.authority.AuthorityUtils
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import java.util.Locale
import kotlin.test.assertEquals

/** Order of the language sources: profile, then the pick of a running setup, then the system language. */
class PanelLocaleResolverTest {

    private val webUsers: WebUserRepository = mock(WebUserRepository::class.java)
    private val settings: SettingsService = mock(SettingsService::class.java)
    private val resolver = PanelLocaleResolver(webUsers, settings)

    @AfterEach
    fun signOut() = SecurityContextHolder.clearContext()

    private fun request(acceptLanguage: String? = null, setupLanguage: String? = null) = MockHttpServletRequest().apply {
        acceptLanguage?.let { addHeader("Accept-Language", it) }
        setupLanguage?.let { session = MockHttpSession().apply { setAttribute(PanelLocaleResolver.SETUP_LANGUAGE, it) } }
    }

    private fun signIn(discordId: Long) {
        val user = DefaultOAuth2User(AuthorityUtils.createAuthorityList("ROLE_USER"), mapOf("id" to discordId.toString()), "id")
        SecurityContextHolder.getContext().authentication = OAuth2AuthenticationToken(user, user.authorities, "discord")
    }

    @Test
    fun `the system language is English unless the owner picks another`() {
        assertEquals("en", LanguageSettings.DEFAULT_LANGUAGE.default)
        assertEquals(PanelLanguage.ENGLISH, PanelLanguage.DEFAULT)
    }

    @Test
    fun `visitors get the system language whatever their browser asks for`() {
        `when`(settings.get(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("de")
        assertEquals(Locale.GERMAN, resolver.resolveLocale(request("en-US,en;q=0.9")))
        assertEquals(Locale.GERMAN, resolver.resolveLocale(request()))

        `when`(settings.get(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("en")
        assertEquals(Locale.ENGLISH, resolver.resolveLocale(request("de-DE")))
    }

    @Test
    fun `the language from the profile beats the system language`() {
        `when`(settings.get(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("en")
        signIn(42L)
        `when`(webUsers.findLanguageByDiscordIdLong(42L)).thenReturn("de")
        assertEquals(Locale.GERMAN, resolver.resolveLocale(request()))

        `when`(webUsers.findLanguageByDiscordIdLong(42L)).thenReturn(null)
        assertEquals(Locale.ENGLISH, resolver.resolveLocale(request("de")), "no choice in the profile: the system language")
    }

    @Test
    fun `the pick in the setup holds for its session only`() {
        `when`(settings.get(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("en")
        assertEquals(Locale.GERMAN, resolver.resolveLocale(request(setupLanguage = "de")))
        assertEquals(Locale.ENGLISH, resolver.resolveLocale(request()))
        assertEquals(Locale.ENGLISH, resolver.resolveLocale(request(setupLanguage = "fr")), "unknown tags are ignored")
    }

    @Test
    fun `an unreadable database never breaks a page`() {
        signIn(7L)
        `when`(webUsers.findLanguageByDiscordIdLong(7L)).thenThrow(IllegalStateException("database down"))
        `when`(settings.get(LanguageSettings.DEFAULT_LANGUAGE)).thenThrow(IllegalStateException("database down"))
        assertEquals(Locale.ENGLISH, resolver.resolveLocale(request(";;;q=x")))
    }
}
