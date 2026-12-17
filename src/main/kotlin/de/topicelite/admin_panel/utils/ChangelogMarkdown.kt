package de.topicelite.admin_panel.utils

import org.springframework.stereotype.Component

/**
 * Renders the **changelog texts** (written in Markdown) into a small, fixed subset of HTML.
 *
 * > ⚠️ **The order is the security:** first the whole text is HTML-escaped, then the allowed markup is
 * > put back in. Never the other way round, or a changelog text could put any HTML/JS on the page. Only
 * > administrators create changelogs, but `th:utext` without escaping first would still be an open door.
 *
 * Deliberately **no** Markdown library: three kinds of markup are needed, and every extra dependency has
 * to be maintained. Discord Markdown (mentions, code blocks, headings) stays in `TicketTranscriptService`,
 * which depends on JDA.
 *
 * Line breaks do **not** become `<br>`: `.cl-body` has `white-space: pre-line`, which already handles
 * them. Both together would double the spacing.
 */
@Component("changelogMarkdown")
class ChangelogMarkdown {

    fun toHtml(text: String?): String {
        if (text.isNullOrBlank()) return ""

        // Pull out inline code first: its content must not be read as Markdown. The placeholder has no
        // special characters and no spaces, so it survives escaping unchanged and keeps the spacing around it.
        val code = mutableListOf<String>()
        var out = Regex("`([^`\\n]+)`").replace(text) { m ->
            code.add(escapeHtml(m.groupValues[1]))
            "INLINECODE${code.size - 1}X"
        }

        out = escapeHtml(out)

        // Bold before italic, otherwise the italic rule eats the asterisks of `**`.
        out = Regex("\\*\\*(.+?)\\*\\*").replace(out) { m -> "<strong>${m.groupValues[1]}</strong>" }
        out = Regex("(?<![*])\\*(?![*])(.+?)(?<![*])\\*(?![*])").replace(out) { m -> "<em>${m.groupValues[1]}</em>" }

        // Bullets: the panel editor types "- ", existing entries already use "•".
        out = Regex("^[ \\t]*- (?=\\S)", RegexOption.MULTILINE).replace(out, "• ")

        code.forEachIndexed { i, c -> out = out.replace("INLINECODE${i}X", "<code>$c</code>") }
        return out
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
