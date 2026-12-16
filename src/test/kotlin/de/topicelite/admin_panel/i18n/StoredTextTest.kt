package de.topicelite.admin_panel.i18n

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Texts stored as tokens show in the reader's language; older German rows stay readable. */
class StoredTextTest {
    private val messages = PanelMessages(PanelMessageSource())

    private fun en(text: String?) = StoredText.resolve(text) { messages.get(it, PanelLanguage.ENGLISH.locale) }
    private fun de(text: String?) = StoredText.resolve(text) { messages.get(it, PanelLanguage.GERMAN.locale) }

    @Test
    fun `a token shows in the language of the reader`() {
        assertEquals("on", en(StoredText.onOff(true)))
        assertEquals("aus", de(StoredText.onOff(false)))
        assertEquals("Code redeemed (IP 203.0.113.7)", en(StoredText.of("stored.setup.code-redeemed", "203.0.113.7")))
        assertEquals("Adjustments: 3", en(StoredText.of("stored.schema.overrides", 3)))
    }

    @Test
    fun `tokens inside a longer text and on several lines are resolved`() {
        val log = "[Backup] " + StoredText.of("js.deploy.log.backup-saved", "[esx]/res") + "\nrsync line\n" +
            StoredText.of("js.deploy.log.retention", "/backups/7", 14)
        assertEquals("[Backup] [esx]/res saved\nrsync line\nBackup is in /backups/7 - kept for 14 days", en(log))
    }

    @Test
    fun `older German values are translated, other texts stay as written`() {
        assertEquals("off", en("aus"))
        assertEquals("(set)", en("(gesetzt)"))
        assertEquals("Setup (code)", en("Einrichtung (Code)"))
        assertEquals("Code redeemed (IP 10.0.0.1)", en("Code eingelöst (IP 10.0.0.1)"))
        assertEquals("Adjustments: 12", en("12 Anpassungen"))
        assertEquals("Title: Welcome\nTimestamp: an", en("Titel: Welcome\nZeitstempel: an"))
        assertEquals("Owner", en("Owner"))
        assertNull(en(null))
    }

    @Test
    fun `setup, settings and txAdmin texts are tokens and older German rows are translated`() {
        assertEquals("Environment (PANEL_SETTING_GENERAL_LANGUAGE)", en(StoredText.of("stored.setting.env-actor", "PANEL_SETTING_GENERAL_LANGUAGE")))
        assertEquals("Environment (PANEL_SETTING_GENERAL_LANGUAGE)", en("Umgebung (PANEL_SETTING_GENERAL_LANGUAGE)"))
        assertEquals("Test login of owner 111, completed", en("Probe-Login von Owner 111, abgeschlossen"))
        assertEquals("Test login of 222 refused (not in panel.owners)", en("Probe-Login von 222 abgewiesen (nicht in panel.owners)"))
        assertEquals("First login of owner 111 in another session, completed", en(StoredText.of("stored.setup.other-session", "111")))
        assertEquals("Discord access saved", en("Discord-Zugang gespeichert"))

        assertEquals("Back to version #12 — typo", en(StoredText.of("txadmin.config.note.rollback", "12") + " — typo"))
        assertEquals("Back to version #12 — typo", en("Zurück auf Stand #12 vom 15.12.2026 13:41 — typo"))
        assertEquals("Taken over from Live", en("Übernommen von Live"))
        assertEquals("Taken over from Live — sync", en("Übernommen von Live — sync"))
        assertEquals("+3 / −1 lines — fix", en("+3 / −1 Zeilen — fix"))
        assertEquals("+3 / −1 Zeilen", de(StoredText.of("txadmin.config.note.lines", "3", "1")))
        assertEquals("Main config txAdmin starts the server with", en("Haupt-Config, mit der txAdmin den Server startet"))
    }

    @Test
    fun `an argument cannot break the token and an unknown key stays visible`() {
        assertEquals("a¦b] saved", en(StoredText.of("js.deploy.log.backup-saved", "a|b⟧")))
        assertEquals("⟦gone.key|x⟧", en(StoredText.of("gone.key", "x")))
    }
}
