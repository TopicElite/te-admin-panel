package de.topicelite.admin_panel.branding

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/** What the panel ships carries no server's name and calls no font service: names come from the settings. */
class NeutralBrandingTest {

    @Test
    fun `templates and static files name no community`() {
        assertEquals(emptyList(), hits(OLD_NAMES))
    }

    @Test
    fun `fonts are served locally`() {
        assertEquals(emptyList(), hits(Regex("fonts\\.(googleapis|gstatic)\\.com")))
    }

    @Test
    fun `no page builds its browser title itself`() {
        assertEquals(emptyList(), hits(Regex("<title")).filterNot { it.startsWith("fragments/layout.html") })
    }

    private fun hits(pattern: Regex): List<String> = SHIPPED.flatMap { root ->
        File(root).walkTopDown()
            .filter { it.isFile && it.extension in TEXT_FILES && !PRIVATE_GUIDE.matches(it.name) }
            .flatMap { file ->
                val path = file.relativeTo(File(root)).invariantSeparatorsPath
                file.readLines().filter(pattern::containsMatchIn).map { "$path: ${it.trim()}" }
            }
            .toList()
    }

    private companion object {
        val OLD_NAMES = Regex("bl[a]ckleaf|bl[ _-]?admin|bl[ -]staff|\\bBL \\|", RegexOption.IGNORE_CASE)
        // docs/handbook goes into the JAR as the user guide under /docs (build.gradle.kts → processResources)
        val SHIPPED = listOf("src/main/resources/templates", "src/main/resources/static", "docs/handbook", "script-modules")
        val TEXT_FILES = setOf("html", "md", "css", "js", "svg", "json", "txt")

        /** Folder guides of the development repository; the export leaves them out. Spelled as a pattern like OLD_NAMES. */
        val PRIVATE_GUIDE = Regex("[C]LAUDE\\.md")
    }
}
