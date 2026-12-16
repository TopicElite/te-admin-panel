package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.i18n.PanelLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** File names and content of the release notes, and the rules every shipped note has to meet. */
class ReleaseNotesTest {

    @Test
    fun `file name gives version and language`() {
        val english = ReleaseNoteFiles.parse("1.0.1.md", "# Fixes\n\n- one\n- two\n")!!
        assertEquals(SemanticVersion(1, 0, 1), english.version)
        assertEquals(PanelLanguage.ENGLISH, english.language)
        assertEquals("Fixes", english.title)
        assertEquals("- one\n- two", english.body)

        val german = ReleaseNoteFiles.parse("1.0.1.de.md", "\r\n# Korrekturen\r\n- eins\r\n")!!
        assertEquals(PanelLanguage.GERMAN, german.language)
        assertEquals("Korrekturen", german.title)
        assertEquals("- eins", german.body)

        assertEquals(SemanticVersion(2, 0, 0, listOf("rc", "1")), ReleaseNoteFiles.parse("2.0.0-rc.1.md", "# x")!!.version)
    }

    @Test
    fun `without heading the version is the title`() {
        val note = ReleaseNoteFiles.parse("1.2.0.md", "- only a point")!!
        assertEquals("1.2.0", note.title)
        assertEquals("- only a point", note.body)
    }

    @Test
    fun `other files are no notes`() {
        listOf("README.md", "1.0.1.txt", "v1.0.1.md", "1.0.1.fr.md", "1.0.md").forEach {
            assertNull(ReleaseNoteFiles.parse(it, "# x"), it)
        }
    }

    @Test
    fun `every shipped note is a final release with English text and a title`() {
        val notes = BundledReleaseNotes().all()
        assertTrue(notes.any { it.version == SemanticVersion(1, 0, 0) }, "1.0.0 is shipped")
        val english = notes.filter { it.language == PanelLanguage.ENGLISH }.map { it.version }.toSet()
        notes.forEach { note ->
            assertTrue(!note.version.isPreRelease, "${note.version}: notes are named after the final version")
            assertTrue(note.version in english, "${note.version}.${note.language.tag}.md has no English ${note.version}.md")
            assertTrue(note.title != note.version.toString(), "${note.version} (${note.language.tag}) starts with a # heading")
            assertTrue(note.body.isNotBlank(), "${note.version} (${note.language.tag}) has a body")
        }
        assertEquals(notes.size, notes.map { it.version to it.language }.toSet().size)
    }
}
