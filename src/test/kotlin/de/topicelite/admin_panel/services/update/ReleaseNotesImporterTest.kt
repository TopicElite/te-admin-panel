package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.entities.Changelog
import de.topicelite.admin_panel.entities.ChangelogReleaseImport
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.repositories.ChangelogReleaseImportRepository
import de.topicelite.admin_panel.repositories.ChangelogRepository
import de.topicelite.admin_panel.entities.ChangelogText
import org.mockito.Mockito.mock
import org.springframework.transaction.PlatformTransactionManager
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which versions get a changelog entry, with which languages, and that nothing comes back once handled. */
class ReleaseNotesImporterTest {

    private val entries = mutableListOf<Changelog>()
    private val handled = mutableListOf<String>()

    private val changelogs = fake<ChangelogRepository> { method, args ->
        when (method) {
            "save" -> (args[0] as Changelog).also { if (it.id == null) { it.id = (entries.size + 1).toLong(); entries += it } }
            "findAll" -> entries.toList()
            else -> error("unexpected $method")
        }
    }

    private val imports = fake<ChangelogReleaseImportRepository> { method, args ->
        when (method) {
            "count" -> handled.size.toLong()
            "findAll" -> handled.map { ChangelogReleaseImport(releaseVersion = it) }
            "saveAll" -> (args[0] as Iterable<*>).map { (it as ChangelogReleaseImport).also { i -> handled += i.releaseVersion } }
            else -> error("unexpected $method")
        }
    }

    private val notes = listOf("1.0.0", "1.0.1", "1.1.0", "1.2.0").flatMap { v ->
        listOf(
            ReleaseNote(SemanticVersion.parse(v)!!, PanelLanguage.ENGLISH, "Title $v", "- point $v"),
        ) + if (v != "1.2.0") listOf(ReleaseNote(SemanticVersion.parse(v)!!, PanelLanguage.GERMAN, "Titel $v", "- Punkt $v")) else emptyList()
    }

    private fun importer(running: String): ReleaseNotesImporter =
        ReleaseNotesImporter({ notes }, changelogs, imports, mock(PlatformTransactionManager::class.java), running)

    @Test
    fun `first start creates only the running version and records the older ones as handled`() {
        assertEquals(listOf("1.1.0"), importer("1.1.0").importNotes())
        assertEquals(listOf("Title 1.1.0"), entries.map { it.title })
        assertEquals("1.1.0", entries.single().version)
        assertEquals(listOf("1.0.0", "1.0.1", "1.1.0"), handled)
    }

    @Test
    fun `an update creates every skipped version, oldest first`() {
        importer("1.0.0").importNotes()
        assertEquals(listOf("1.0.1", "1.1.0", "1.2.0"), importer("1.2.0").importNotes())
        assertEquals(listOf("1.0.0", "1.0.1", "1.1.0", "1.2.0"), entries.map { it.version })
        assertTrue(entries.zipWithNext().all { (a, b) -> a.id!! < b.id!! }, "newest has the highest id")
    }

    @Test
    fun `a handled version never comes back, also after its entry was deleted`() {
        importer("1.0.1").importNotes()
        entries.clear()
        assertEquals(emptyList(), importer("1.0.1").importNotes())
        assertEquals(emptyList(), importer("1.0.0").importNotes())
        assertTrue(entries.isEmpty())
    }

    @Test
    fun `a new installation gets English as base text and every translation`() {
        importer("1.1.0").importNotes()
        val entry = entries.single()
        assertEquals("Title 1.1.0" to "- point 1.1.0", entry.title to entry.body)
        assertEquals(mapOf("de" to ChangelogText("Titel 1.1.0", "- Punkt 1.1.0")), entry.translations)
    }

    @Test
    fun `a version without translation has the English text only`() {
        importer("1.1.0").importNotes()
        importer("1.2.0").importNotes()
        assertEquals("Title 1.2.0", entries.last().title)
        assertTrue(entries.last().translations.isEmpty())
    }

    @Test
    fun `entries imported in one language get the missing ones without a new id`() {
        handled += listOf("1.0.0", "1.0.1")
        entries += Changelog(title = "Titel 1.0.1", version = "1.0.1", body = "- Punkt 1.0.1", id = 7)
        entries += Changelog(title = "Title 1.0.0", version = "1.0.0", body = "- point 1.0.0", id = 5)

        assertEquals(listOf(7L, 5L), importer("1.0.1").completeTranslations())
        val (german, english) = entries
        assertEquals(7L, german.id)
        assertEquals("Title 1.0.1" to "- point 1.0.1", german.title to german.body)
        assertEquals(mapOf("de" to ChangelogText("Titel 1.0.1", "- Punkt 1.0.1")), german.translations)
        assertEquals(mapOf("de" to ChangelogText("Titel 1.0.0", "- Punkt 1.0.0")), english.translations)
        assertEquals(emptyList(), importer("1.0.1").completeTranslations(), "second start changes nothing")
    }

    @Test
    fun `edited and hand-written entries are left alone`() {
        entries += Changelog(title = "Titel 1.0.1", version = "1.0.1", body = "- Punkt 1.0.1, edited", id = 1)
        entries += Changelog(title = "Title 1.0.0", version = "1.0.0", body = "- point 1.0.0", authorName = "admin", id = 2)
        entries += Changelog(title = "Own", version = "9.9.9", body = "- own", id = 3)
        assertEquals(emptyList(), importer("1.0.1").completeTranslations())
        assertTrue(entries.all { it.translations.isEmpty() })
        assertEquals("Titel 1.0.1", entries.first().title)
    }

    @Test
    fun `development builds and pre-releases of an unreleased version`() {
        assertEquals(emptyList(), importer("0.1.0-SNAPSHOT").importNotes())
        assertEquals(emptyList(), importer("1.1.0-SNAPSHOT").importNotes())
        assertEquals(emptyList(), importer("unknown").importNotes())
        assertTrue(handled.isEmpty())
        assertEquals(listOf("1.0.1"), importer("1.1.0-rc.1").importNotes())
    }

    private inline fun <reified T : Any> fake(crossinline answer: (String, Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            when (method.name) {
                "toString" -> "fake ${T::class.simpleName}"
                "hashCode" -> 0
                "equals" -> false
                else -> answer(method.name, args ?: emptyArray())
            }
        } as T
}
