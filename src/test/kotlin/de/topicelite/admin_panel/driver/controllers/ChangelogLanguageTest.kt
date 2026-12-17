package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.Changelog
import de.topicelite.admin_panel.entities.ChangelogText
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.repositories.ChangelogRepository
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.utils.ChangelogMarkdown
import org.junit.jupiter.api.AfterEach
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.context.i18n.LocaleContextHolder
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap
import java.util.Locale
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals

/** The popup and the edit form use the reader's language, with the base text as fallback. */
class ChangelogLanguageTest {

    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val repository: ChangelogRepository = mock(ChangelogRepository::class.java)
    private val authentication: Authentication = TestingAuthenticationToken("someone", null)
    private val controller = ChangelogController(
        login, repository, mock(WebUserService::class.java), ChangelogMarkdown(), mock(PanelMessages::class.java),
        mock(SettingsService::class.java),
    )

    private val release = Changelog(
        title = "Title", body = "- point", version = "1.1.0", id = 2,
        translations = mutableMapOf("de" to ChangelogText("Titel", "- Punkt")),
    )
    private val own = Changelog(title = "Own", body = "- own", id = 1)

    init {
        `when`(login.getWebUser(authentication)).thenReturn(
            WebUser(user = User(username = "Team", discordIdLong = 99L), administratorGranted = true),
        )
        `when`(repository.findByIdGreaterThanOrderByIdDesc(0L)).thenReturn(listOf(release, own))
        `when`(repository.findById(2L)).thenReturn(Optional.of(release))
    }

    @AfterEach
    fun resetLocale() = LocaleContextHolder.resetLocaleContext()

    private fun popupAs(locale: Locale): List<Pair<Any?, Any?>> {
        LocaleContextHolder.setLocale(locale)
        return controller.unseen(authentication).map { it["title"] to it["body"] }
    }

    @Test
    fun `English and German readers get their version, entries without translation the base text`() {
        assertEquals(listOf<Pair<Any?, Any?>>("Title" to "- point", "Own" to "- own"), popupAs(Locale.ENGLISH))
        assertEquals(listOf<Pair<Any?, Any?>>("Titel" to "- Punkt", "Own" to "- own"), popupAs(Locale.GERMAN))
    }

    @Test
    fun `an unknown language falls back to English`() {
        assertEquals(listOf<Pair<Any?, Any?>>("Title" to "- point", "Own" to "- own"), popupAs(Locale.FRENCH))
    }

    @Test
    fun `saving in German changes only the German version`() {
        LocaleContextHolder.setLocale(Locale.GERMAN)
        controller.save(2L, "Neu", "PANEL", "1.1.0", "- neu", authentication, RedirectAttributesModelMap())
        assertEquals(ChangelogText("Neu", "- neu"), release.translations["de"])
        assertEquals("Title" to "- point", release.title to release.body)
    }
}
