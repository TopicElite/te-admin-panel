package de.topicelite.admin_panel.templates

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * File uploads use the panel's picker (`fragments/file-input.html :: picker`), never the bare browser field:
 * its button text is the browser's own, cannot be translated and does not follow the design.
 */
class FileInputTemplateTest {

    @Test
    fun `no bare file input outside the picker fragment`() {
        val found = File(TEMPLATES).walkTopDown()
            .filter { it.isFile && it.extension == "html" }
            .map { it.relativeTo(File(TEMPLATES)).invariantSeparatorsPath to it.readText().replace(COMMENT, " ") }
            .filter { (path, text) -> path != PICKER && FILE_INPUT.containsMatchIn(text) }
            .map { it.first }
            .toList()
        assertEquals(emptyList(), found, "Use ~{fragments/file-input :: picker(…)} instead of <input type=\"file\">")
    }

    @Test
    fun `picker fragment and its script exist`() {
        assertTrue(FILE_INPUT.containsMatchIn(File(TEMPLATES, PICKER).readText()))
        assertTrue(File("src/main/resources/templates/fragments/layout.html").readText().contains("/js/file-input.js"))
    }

    private companion object {
        const val TEMPLATES = "src/main/resources/templates"
        const val PICKER = "fragments/file-input.html"
        val FILE_INPUT = Regex("type\\s*=\\s*[\"']file[\"']", RegexOption.IGNORE_CASE)
        val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    }
}
