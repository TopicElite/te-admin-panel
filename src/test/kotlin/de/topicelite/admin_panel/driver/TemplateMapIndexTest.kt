package de.topicelite.admin_panel.driver

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/**
 * In SpEL, `map[key]` with a bare word in the brackets looks up the literal string "key", not the
 * variable `key`. On a `Map` that silently gives `null` (empty cells, IDs instead of names) or, with an
 * enum key, breaks the page while rendering (import preview, found 02.12.2026). Templates use
 * `map.get(key)` or a method on the model instead. Lists are not affected; their index is evaluated.
 */
class TemplateMapIndexTest {

    @Test
    fun `no map lookup with a bare variable in brackets`() {
        val found = File(TEMPLATES).walkTopDown()
            .filter { it.isFile && it.extension == "html" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    val path = file.relativeTo(File(TEMPLATES)).invariantSeparatorsPath
                    val hits = EXPRESSION.findAll(line).flatMap { BARE_INDEX.findAll(it.value) }.map { it.value }
                        .filterNot { "$path $it" in LIST_INDEXES }.toList()
                    if (hits.isEmpty()) null else "$path:${index + 1} ${hits.joinToString()}"
                }
            }.toList()
        assertEquals(emptyList(), found, "Use map.get(key) instead of map[key] in templates")
    }

    companion object {
        const val TEMPLATES = "src/main/resources/templates"

        /** A Thymeleaf `${…}` expression (JavaScript in script blocks has no such brackets inside). */
        private val EXPRESSION = Regex("""\$\{[^}]*}""")

        /** `name[word]`; `.![…]` projections and quoted keys do not match. */
        private val BARE_INDEX = Regex("""(?<![.!?\w])[a-zA-Z_]\w*\[[a-zA-Z_]\w*]""")

        /** Index into a list, where SpEL does evaluate the variable. */
        private val LIST_INDEXES = emptySet<String>()
    }
}
