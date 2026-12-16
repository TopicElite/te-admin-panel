package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.branding.Branding
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SettingsService
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The texts te_staff fills itself keep their own placeholders as `{name}` (te_staff/server/core/gametexts.lua); every text
 * sent comes in the system language, stored or default.
 */
class GameTextsForStaffTest {

    private val service = DiscordTemplateService(
        mock(StoredMessageTemplateRepository::class.java), mock(PanelAuditEntryRepository::class.java),
        mock(Branding::class.java), mock(SettingsService::class.java), MainConfig(), mock(DiscordGateway::class.java),
    )

    @Test
    fun `own placeholders stay for te_staff`() {
        val bundle = service.gameTextsForStaff()

        assertEquals("{maintenance.title}", bundle.cards.getValue("CONNECT_MAINTENANCE").title)
        assertContains(bundle.cards.getValue("CONNECT_MAINTENANCE").text, "{queue.position}")
        assertContains(bundle.texts.getValue("KICK_STAFF"), "{reason}")
        assertContains(bundle.texts.getValue("KICK_STAFF"), "{staff.name}")
        assertContains(bundle.texts.getValue("CONNECT_QUEUE"), "{queue.size}")
    }

    @Test
    fun `only the kinds te_staff fills itself`() {
        val bundle = service.gameTextsForStaff()
        val expected = GameTextKind.entries.filter { it.filledInGame }.map { it.name }.toSet()

        assertEquals(expected, bundle.cards.keys + bundle.texts.keys)
        assertFalse("KICK_BAN" in bundle.texts)
        assertFalse("CONNECT_BANNED" in bundle.cards)
    }

    @Test
    fun `texts follow the system language, each with its own stored version`() {
        val settings = mock(SettingsService::class.java)
        val repository = mock(StoredMessageTemplateRepository::class.java)
        `when`(repository.findAll()).thenReturn(listOf(StoredMessageTemplate(kind = "KICK_SECURITY", language = "de", description = "Eigener Text")))
        val templates = DiscordTemplateService(
            repository, mock(PanelAuditEntryRepository::class.java), mock(Branding::class.java), settings, MainConfig(), mock(DiscordGateway::class.java),
        )

        `when`(settings.find(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("de")
        assertEquals(PanelLanguage.GERMAN, templates.language())
        assertEquals("Eigener Text", templates.gameText(GameTextKind.KICK_SECURITY))
        assertEquals("Zugang wird geprüft …", templates.gameTextsForStaff().texts["CONNECT_CHECKING"])
        assertEquals("verbal verwarnt", templates.value("warn.verbal"))

        // Switching the system language takes the other version: here the English default
        `when`(settings.find(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("en")
        assertEquals("Security violation detected.", templates.gameText(GameTextKind.KICK_SECURITY))
        assertEquals("Checking access …", templates.gameTextsForStaff().texts["CONNECT_CHECKING"])
        assertEquals(listOf(PanelLanguage.GERMAN), templates.customizedLanguages(GameTextKind.KICK_SECURITY))
    }

    @Test
    fun `an unknown system language sends English`() {
        val settings = mock(SettingsService::class.java)
        `when`(settings.find(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("fr")
        val templates = DiscordTemplateService(
            mock(StoredMessageTemplateRepository::class.java), mock(PanelAuditEntryRepository::class.java),
            mock(Branding::class.java), settings, MainConfig(), mock(DiscordGateway::class.java),
        )
        assertEquals(PanelLanguage.ENGLISH, templates.language())
    }
}
