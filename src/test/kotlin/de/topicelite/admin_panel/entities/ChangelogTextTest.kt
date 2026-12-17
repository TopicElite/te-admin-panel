package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.i18n.PanelLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which language version a reader sees, and that an edit lands in the version the editor saw. */
class ChangelogTextTest {

    private fun release() = Changelog(
        title = "Title", body = "- point", version = "1.1.0",
        translations = mutableMapOf("de" to ChangelogText("Titel", "- Punkt")),
    )

    @Test
    fun `English and German readers see their language`() {
        assertEquals(ChangelogText("Title", "- point"), release().textFor(PanelLanguage.ENGLISH))
        assertEquals(ChangelogText("Titel", "- Punkt"), release().textFor(PanelLanguage.GERMAN))
    }

    @Test
    fun `without a translation every reader gets the base text`() {
        val own = Changelog(title = "Wartung", body = "- heute")
        assertEquals(ChangelogText("Wartung", "- heute"), own.textFor(PanelLanguage.ENGLISH))
        assertEquals(ChangelogText("Wartung", "- heute"), own.textFor(PanelLanguage.GERMAN))
    }

    @Test
    fun `an edit changes only the version in the editor's language`() {
        val german = release().apply { edit(PanelLanguage.GERMAN, "Neu", "- neu") }
        assertEquals(ChangelogText("Neu", "- neu"), german.textFor(PanelLanguage.GERMAN))
        assertEquals(ChangelogText("Title", "- point"), german.textFor(PanelLanguage.ENGLISH))

        val english = release().apply { edit(PanelLanguage.ENGLISH, "New", "- new") }
        assertEquals(ChangelogText("New", "- new"), english.textFor(PanelLanguage.ENGLISH))
        assertEquals(ChangelogText("Titel", "- Punkt"), english.textFor(PanelLanguage.GERMAN))
    }
}
