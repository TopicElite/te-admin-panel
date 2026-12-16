package de.topicelite.admin_panel.security

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/** Rules every template keeps for the browser's XSS defences (`docs/security.md`). */
class TemplateSecurityTest {

    /**
     * Thymeleaf escapes by default; `th:utext` and the inline form `[(…)]` do not. Every such place needs a
     * reason why its content is safe HTML, written in [ALLOWED_UNESCAPED]. A new one without an entry fails here.
     */
    @Test
    fun `unescaped output only where it is listed`() {
        val found = hits(UNESCAPED).filterNot { isComment(it.line) }.map { "${it.path}: ${UNESCAPED.find(it.line)!!.value}" }
        assertEquals(emptyList(), found.filterNot { hit -> ALLOWED_UNESCAPED.keys.any { hit.startsWith("$it:") } },
            "Unescaped output without an entry in ALLOWED_UNESCAPED")
        assertEquals(ALLOWED_UNESCAPED.keys.sorted(), found.map { it.substringBefore(':') }.distinct().sorted(),
            "Stale entry in ALLOWED_UNESCAPED")
    }

    /** The CSP allows inline `<script>` blocks only with the nonce of the request (`SecurityHeadersFilter`). */
    @Test
    fun `every inline script block carries the nonce`() {
        val missing = hits(SCRIPT_TAG)
            .filterNot { NONCE in it.line || EXTERNAL_OR_REPLACED.containsMatchIn(it.line) }
            .map { "${it.path}: ${it.line.trim().take(80)}" }
        assertEquals(emptyList(), missing)
    }

    /**
     * The CSP blocks inline event handlers (`onclick="…"`, `th:onclick`, `th:attr="onclick=…"`) and `javascript:` URLs,
     * in templates and in HTML strings that scripts build. Pages bind through `data-action` (`static/js/actions.js`).
     * Comments are ignored, so the rule can be explained where it applies.
     */
    @Test
    fun `no inline event handlers or javascript URLs`() {
        val found = sources().flatMap { (path, text) ->
            val code = withoutComments(text)
            (INLINE_HANDLER.findAll(code) + JAVASCRIPT_URL.findAll(code)).map { "$path: ${it.value}" }.toList()
        }
        assertEquals(emptyList(), found, "Use data-action and TEActions.register instead (docs/architecture.md#frontend)")
    }

    private data class Hit(val path: String, val line: String)

    /** Resource folders of the core and of every script module present (`script-modules/<module>/`). */
    private val resourceRoots: List<String> = listOf("src/main/resources") +
        File("script-modules").listFiles { f -> f.isDirectory }.orEmpty().map { "${it.path}/src/main/resources" }.sorted()

    /** Templates and the panel's own scripts (not `static/vendor`) as path and text. */
    private fun sources(): List<Pair<String, String>> = resourceRoots.flatMap { root ->
        listOf("$root/$TEMPLATES" to "html", "$root/$SCRIPTS" to "js")
    }.flatMap { (dir, ext) ->
        File(dir).walkTopDown().filter { it.isFile && it.extension == ext }
            .map { it.relativeTo(File(dir)).invariantSeparatorsPath to it.readText() }.toList()
    }

    private fun withoutComments(text: String) = text.replace(BLOCK_COMMENT, " ")
        .lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")

    private fun hits(pattern: Regex): List<Hit> = resourceRoots.map { File("$it/$TEMPLATES") }.flatMap { dir ->
        dir.walkTopDown()
            .filter { it.isFile && it.extension == "html" }
            .flatMap { file ->
                val path = file.relativeTo(dir).invariantSeparatorsPath
                file.readLines().filter(pattern::containsMatchIn).map { Hit(path, it) }
            }
            .toList()
    }

    private fun isComment(line: String) = line.trimStart().let { it.startsWith("<!--") || it.startsWith("//") }

    private companion object {
        const val TEMPLATES = "templates"
        const val SCRIPTS = "static/js"
        const val NONCE = "th:nonce=\"\${cspNonce}\""
        val UNESCAPED = Regex("th:utext=\"[^\"]*\"|\\[\\(.*?\\)]")
        val SCRIPT_TAG = Regex("<script[\\s>]")
        val EXTERNAL_OR_REPLACED = Regex("<script[^>]*\\b(th:src|src|th:replace)=")
        val BLOCK_COMMENT = Regex("<!--.*?-->|/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)

        /** `on…=` followed by a quote (also escaped inside a JS string), not as a property (`img.onerror =`). */
        val INLINE_HANDLER = Regex(
            "(?<![\\w.$-])(?:th:)?on(?:click|dblclick|change|input|submit|reset|key\\w+|load|error|abort|focus\\w*|blur|" +
                "mouse\\w+|pointer\\w+|touch\\w+|drag\\w*|drop|scroll|wheel|contextmenu|paste|copy|cut|toggle|select|" +
                "invalid|resize|beforeunload|unload|animation\\w+|transition\\w+)\\s*=\\s*\\\\?[\"']" +
                "|setAttribute\\(\\s*[\"']on",
            RegexOption.IGNORE_CASE,
        )
        val JAVASCRIPT_URL = Regex("javascript:", RegexOption.IGNORE_CASE)

        /** Template → why its unescaped output is safe. */
        val ALLOWED_UNESCAPED = mapOf(
            "changelog/list.html" to "ChangelogMarkdown.toHtml escapes the whole text first, then inserts strong/em/code",
            "docs/page.html" to "HandbookMarkdown renders the guide from the JAR with escapeHtml and sanitizeUrls (HandbookMarkdownTest)",
        )
    }
}
