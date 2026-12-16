package de.topicelite.admin_panel.handbook

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/**
 * The Markdown files of the user guide (`docs/handbook/`, and `script-modules/<module>/docs/handbook/` for the pages
 * of script modules) fit the panel: every page of [HandbookPage] exists in
 * both languages with the same anchors, every `data-rights` token names a right that exists, and every link
 * inside the guide reaches a page and an anchor. The website's strict build checks its own links; this test
 * guards what only the panel reads.
 */
class HandbookPagesTest {

    private val folder = File("docs/handbook")

    /** The core folder and the handbook folder of every script module present. */
    private val folders: List<File> = listOf(folder) +
        (File("script-modules").listFiles { f -> f.isDirectory }?.map { File(it, "docs/handbook") }?.filter { it.isDirectory }.orEmpty())

    private fun fileOf(name: String): File = folders.map { File(it, name) }.firstOrNull { it.exists() } ?: File(folder, name)
    private fun text(name: String) = fileOf(name).readText()

    @Test
    fun `every page exists in English and German, and every file is a page`() {
        val expected = HandbookPage.entries.flatMap { listOf("${it.slug}.md", "${it.slug}.de.md") }.sorted()
        val actual = folders.flatMap { dir -> dir.listFiles { file -> file.extension == "md" }!!.map { it.name } }.sorted()
        assertEquals(expected, actual)
    }

    @Test
    fun `core pages live in docs, module pages in their module folder`() {
        assertEquals(
            HandbookPage.core.flatMap { listOf("${it.slug}.md", "${it.slug}.de.md") }.sorted(),
            folder.listFiles { file -> file.extension == "md" }!!.map { it.name }.sorted(),
        )
    }

    @Test
    fun `both languages have the same anchors and rights`() {
        val problems = HandbookPage.entries.mapNotNull { page ->
            val english = HandbookMarkdown.headings(text("${page.slug}.md")).map { it.anchor to it.rights }
            val german = HandbookMarkdown.headings(text("${page.slug}.de.md")).map { it.anchor to it.rights }
            "${page.slug}: $english != $german".takeIf { english != german }
        }
        assertEquals(emptyList(), problems)
    }

    @Test
    fun `every heading has an anchor`() {
        val problems = files().flatMap { (name, markdown) ->
            HandbookMarkdown.headings(markdown).filter { it.anchor == null }.map { "$name: ${it.text}" }
        }
        assertEquals(emptyList(), problems)
    }

    @Test
    fun `every right in data-rights exists`() {
        val problems = files().flatMap { (name, markdown) ->
            HandbookMarkdown.headings(markdown).flatMap { it.rights }.flatMap { it.split('&') }
                .filterNot { it == "admin" || it in HandbookService.PANEL_RIGHTS || it.removePrefix("ic:") in HandbookService.IC_RIGHTS && it.startsWith("ic:") }
                .map { "$name: $it" }
        }
        assertEquals(emptyList(), problems)
    }

    @Test
    fun `links inside the guide reach a page and an anchor`() {
        val anchors = files().associate { (name, markdown) -> name to HandbookMarkdown.headings(markdown).mapNotNull { it.anchor }.toSet() }
        val problems = files().flatMap { (name, markdown) ->
            val german = name.endsWith(".de.md")
            HandbookMarkdown.links(markdown).mapNotNull { link ->
                val path = link.substringBefore('#')
                val anchor = link.substringAfter('#', "")
                when {
                    link.startsWith("http") -> null
                    path.isEmpty() -> "$name: $link".takeIf { anchor !in anchors.getValue(name) }
                    path.startsWith("../") -> "$name: $link".takeUnless { File(folder, path).exists() }
                    else -> {
                        val slug = path.removeSuffix(".md").removeSuffix(".de")
                        val target = if (german) "$slug.de.md" else "$slug.md"
                        when {
                            target !in anchors -> "$name: $link (no such page)"
                            anchor.isNotEmpty() && anchor !in anchors.getValue(target) -> "$name: $link (no such anchor)"
                            else -> null
                        }
                    }
                }
            }
        }
        assertEquals(emptyList(), problems)
    }

    private fun files(): List<Pair<String, String>> =
        folders.flatMap { dir -> dir.listFiles { file -> file.extension == "md" }!!.toList() }.sortedBy { it.name }.map { it.name to it.readText() }
}
