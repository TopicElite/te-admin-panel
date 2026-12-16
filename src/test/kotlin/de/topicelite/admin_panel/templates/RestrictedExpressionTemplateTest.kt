package de.topicelite.admin_panel.templates

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Thymeleaf evaluates some places in "restricted mode": fragment expressions and their parameters, `th:utext`,
 * `th:attr`/`th:attrappend`/`th:attrprepend`, the `th:href`/`th:src` expression outside the link parameters, every
 * attribute without a processor of its own (`th:data-*`, `th:aria-*` …), `th:on*`, preprocessing `__…__` and
 * unescaped inlining `[(…)]`. In the Thymeleaf 3.1 releases of Spring Boot 4.2 a bean reference (`@bean`) is refused there just like `new`,
 * `T(…)` and `param`: the page answers 500 ("Instantiation of new objects and access to static classes or
 * parameters is forbidden in this context") as soon as the line is rendered.
 *
 * The fix is always the same: compute the value in a normal context first (`th:with` on the element or on a
 * surrounding `th:block` — `th:replace` runs before `th:with` of its own element) and pass only the variable.
 * This test reads every template, so the pattern cannot come back on a page no rendering test opens.
 */
class RestrictedExpressionTemplateTest {

    @Test
    fun `no bean access or other forbidden expressions where Thymeleaf restricts them`() {
        val found = templates().flatMap { (path, text) -> violations(text).map { "$path:${it.line}  ${it.context}  \${${it.expression}}" } }
        assertEquals(
            emptyList(), found,
            "Restricted context: move the expression into th:with (on a surrounding th:block for th:replace/th:insert) and pass the variable",
        )
    }

    @Test
    fun `the check finds the forms that broke pages`() {
        val broken = listOf(
            """<div th:replace="~{fragments/game-feature :: other-server(${'$'}{@gameDataServers.currentPage()} ?: '/x')}"></div>""",
            """<div th:utext="${'$'}{@changelogMarkdown.toHtml(cl.body)}"></div>""",
            """<a th:href="${'$'}{@handbookService.websiteLink(s.docs, #locale)}"></a>""",
            """<a th:href="@{${'$'}{@links.base()}(page=1)}"></a>""",
            """<div th:data-x="${'$'}{@bean.value}"></div>""",
            """<div th:attr="data-x=${'$'}{T(java.lang.Math).random()}"></div>""",
            """<p th:text="__${'$'}{@bean.key}__"></p>""",
            """<script>const a = [(${'$'}{param.x})];</script>""",
        )
        broken.forEach { assertTrue(violations(it).isNotEmpty(), "not found: $it") }

        val fine = listOf(
            """<th:block th:with="back=${'$'}{@gameDataServers.currentPage()}"><div th:replace="~{f :: x(${'$'}{back})}"></div></th:block>""",
            """<p th:text="${'$'}{@panelMessages.get(x)}" th:if="${'$'}{@primaryServer.get() != null}"></p>""",
            """<a th:href="@{/x(page=${'$'}{@paging.next()})}"></a>""",
            """<div th:utext="${'$'}{html}" th:title="${'$'}{'mail@example.org'}"></div>""",
            """<input th:value="${'$'}{@bean.value}">""",
        )
        fine.forEach { assertEquals(emptyList(), violations(it), "false alarm: $it") }
    }

    private data class Violation(val line: Int, val context: String, val expression: String)

    private fun templates(): List<Pair<String, String>> = ROOTS.flatMap { root ->
        val dir = File(root)
        dir.walkTopDown().filter { it.isFile && it.extension == "html" }
            .map { "$root/${it.relativeTo(dir).invariantSeparatorsPath}" to it.readText() }.toList()
    }

    private fun violations(source: String): List<Violation> {
        val text = source.replace(COMMENT) { m -> m.value.replace(Regex("[^\\n]"), " ") }
        val result = mutableListOf<Violation>()
        fun check(offset: Int, context: String, part: String) =
            variableExpressions(part).filter(::forbidden).forEach { result += Violation(lineOf(text, offset), context, it) }

        ATTRIBUTE.findAll(text).forEach { m ->
            val name = m.groupValues[1]
            val value = m.groupValues[2]
            val context = "th:$name"
            when {
                name in WHOLE_VALUE_RESTRICTED || name.startsWith("on") || name !in NORMAL -> check(m.range.first, context, value)
                name == "href" || name == "src" -> check(m.range.first, context, withoutLinkParameters(value))
                else -> {
                    FRAGMENT.findAll(value).forEach { check(m.range.first, "$context ~{…}", it.value) }
                    LINK_BASE.findAll(value).forEach { check(m.range.first, "$context @{…}", it.groupValues[1]) }
                }
            }
            PREPROCESSING.findAll(value).forEach { check(m.range.first, "$context __…__", it.groupValues[1]) }
        }
        UNESCAPED_INLINE.findAll(text).forEach { check(it.range.first, "[(…)]", it.groupValues[1]) }
        return result.distinct()
    }

    /** Contents of every `${…}` and `*{…}`, braces inside string literals ignored. */
    private fun variableExpressions(value: String): List<String> {
        val found = mutableListOf<String>()
        var i = 0
        while (i < value.length - 1) {
            if ((value[i] == '$' || value[i] == '*') && value[i + 1] == '{') {
                var depth = 1
                var j = i + 2
                var inLiteral = false
                while (j < value.length && depth > 0) {
                    when {
                        value[j] == '\'' -> inLiteral = !inLiteral
                        !inLiteral && value[j] == '{' -> depth++
                        !inLiteral && value[j] == '}' -> depth--
                    }
                    j++
                }
                found += value.substring(i + 2, (j - 1).coerceAtLeast(i + 2))
                i = j
            } else i++
        }
        return found
    }

    /** What `SpringStandardExpressionUtils.containsExternalAccess` refuses, outside string literals. */
    private fun forbidden(expression: String): Boolean {
        val code = expression.replace(STRING_LITERAL, "''")
        return '@' in code || SINGLE_AMPERSAND.containsMatchIn(code) || PARAM.containsMatchIn(code) ||
            NEW.containsMatchIn(code) || STATIC.containsMatchIn(code)
    }

    /** Link parameters `@{/path(name=${…})}` are evaluated normally; everything else of `th:href`/`th:src` is not. */
    private fun withoutLinkParameters(value: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            if (!value.startsWith("@{", i)) {
                out.append(value[i++])
                continue
            }
            // Inside @{…}: the first "(" outside ${…} opens the parameters, which run to the matching ")"
            out.append("@{")
            i += 2
            var expressionDepth = 0
            while (i < value.length && !(expressionDepth == 0 && value[i] == '}')) {
                val c = value[i]
                if (expressionDepth == 0 && c == '(') {
                    var parens = 1
                    i++
                    while (i < value.length && parens > 0) {
                        if (value[i] == '(') parens++ else if (value[i] == ')') parens--
                        i++
                    }
                    continue
                }
                if ((c == '$' || c == '*') && value.startsWith("{", i + 1)) {
                    expressionDepth++
                    out.append(c).append('{')
                    i += 2
                    continue
                }
                if (c == '}' && expressionDepth > 0) expressionDepth--
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun lineOf(text: String, offset: Int) = text.substring(0, offset).count { it == '\n' } + 1

    private companion object {
        val ROOTS: List<String> = listOf("src/main/resources/templates") +
            File("script-modules").listFiles { f -> f.isDirectory }.orEmpty()
                .map { "${it.path}/src/main/resources/templates" }.filter { File(it).isDirectory }.sorted()

        val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
        val ATTRIBUTE = Regex("\\bth:([\\w-]+)\\s*=\\s*\"([^\"]*)\"")
        val FRAGMENT = Regex("~\\{.*", RegexOption.DOT_MATCHES_ALL)
        val LINK_BASE = Regex("@\\{\\s*(\\$\\{[^}]*})")
        val PREPROCESSING = Regex("__(.*?)__")
        val UNESCAPED_INLINE = Regex("\\[\\((.*?)\\)]", RegexOption.DOT_MATCHES_ALL)

        val STRING_LITERAL = Regex("'[^']*'")
        val SINGLE_AMPERSAND = Regex("(?<!&)&(?!&)")
        val PARAM = Regex("(?<![\\w.$])param\\b")
        val NEW = Regex("(?<![\\w.])new\\s")
        val STATIC = Regex("(?<![\\w.])T\\s*\\(")

        /** Attributes whose whole value Thymeleaf evaluates restricted. */
        val WHOLE_VALUE_RESTRICTED = setOf(
            "utext", "attr", "attrappend", "attrprepend", "alt-title", "lang-xmllang", "replace", "insert", "include",
        )

        /**
         * Attributes with a processor that evaluates normally (Thymeleaf standard and Spring dialect, the panel's own
         * dialect adds none). Any other `th:` attribute is a "default attribute" and evaluated restricted.
         */
        val NORMAL = setOf(
            "text", "value", "if", "unless", "each", "with", "object", "field", "switch", "case", "href", "src",
            "action", "method", "formaction", "formmethod", "class", "classappend", "style", "styleappend", "errors",
            "errorclass", "uerrors", "remove", "inline", "block", "fragment", "ref", "assert", "id", "name", "type",
            "alt", "xmlbase", "xmllang", "xmlspace",
            // th:<attr> processors that set the HTML attribute of the same name
            "abbr", "accept", "accept-charset", "accesskey", "align", "archive", "audio", "autocomplete", "axis",
            "background", "bgcolor", "border", "cellpadding", "cellspacing", "challenge", "charset", "cite", "classid",
            "codebase", "codetype", "cols", "colspan", "compact", "content", "contenteditable", "contextmenu", "data",
            "datetime", "dir", "draggable", "dropzone", "enctype", "for", "form", "formenctype", "formtarget",
            "frame", "frameborder", "headers", "height", "high", "hreflang", "hspace", "http-equiv", "icon", "keytype",
            "kind", "label", "lang", "list", "longdesc", "low", "manifest", "marginheight", "marginwidth", "max",
            "maxlength", "media", "min", "minlength", "optimum", "pattern", "placeholder", "poster", "preload",
            "radiogroup", "rel", "rev", "rows", "rowspan", "rules", "sandbox", "scheme", "scope", "scrolling", "size",
            "sizes", "span", "spellcheck", "standby", "srclang", "start", "step", "summary", "tabindex", "target",
            "title", "usemap", "valuetype", "vspace", "width", "wrap",
            "async", "autofocus", "autoplay", "checked", "controls", "declare", "default", "defer", "disabled",
            "formnovalidate", "hidden", "ismap", "loop", "multiple", "novalidate", "nowrap", "open", "pubdate",
            "readonly", "required", "reversed", "selected", "scoped", "seamless",
        )
    }
}
