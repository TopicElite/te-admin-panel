package de.topicelite.admin_panel.utils

/**
 * Discord-Markdown aus gesendeten Posts → kleine, sichere HTML-Teilmenge für die Website.
 *
 * Erst wird der **ganze** Text escaped, danach kommen nur feste Tags ohne Attribute dazu. Mentions,
 * eigene Emojis und Spoiler-Klammern fallen weg, Links werden zu reinem Text. Abgesichert durch
 * `DiscordWebMarkdownTest`.
 */
object DiscordWebMarkdown {
    private val MENTION = Regex("<(@[!&]?|#)\\d+>")
    private val CUSTOM_EMOJI = Regex("<a?:([A-Za-z0-9_~]+):\\d+>")
    private val TIMESTAMP = Regex("<t:\\d+(:[a-zA-Z])?>")
    private val LINK = Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)")

    private fun clean(markdown: String): String = markdown
        .replace(MENTION, "")
        .replace(CUSTOM_EMOJI, "")
        .replace(TIMESTAMP, "")
        .replace(LINK) { it.groupValues[1] }
        .replace("||", "")

    /** Eine Zeile ohne Blockauszeichnung, sicher als HTML. */
    fun inlineHtml(text: String): String = inline(clean(text))

    fun toHtml(markdown: String): String {
        val cleaned = clean(markdown)
        val out = StringBuilder()
        var inList = false
        fun closeList() {
            if (inList) out.append("</ul>")
            inList = false
        }
        cleaned.lines().forEach { raw ->
            val line = raw.trimEnd()
            when {
                line.isBlank() -> closeList()
                line.startsWith("### ") -> { closeList(); out.append("<h4>").append(inline(line.drop(4))).append("</h4>") }
                line.startsWith("## ") -> { closeList(); out.append("<h3>").append(inline(line.drop(3))).append("</h3>") }
                line.startsWith("# ") -> { closeList(); out.append("<h3>").append(inline(line.drop(2))).append("</h3>") }
                line.startsWith("-# ") -> { closeList(); out.append("<p class=\"cl-sub\">").append(inline(line.drop(3))).append("</p>") }
                line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") -> {
                    if (!inList) out.append("<ul>")
                    inList = true
                    out.append("<li>").append(inline(line.trimStart().drop(2))).append("</li>")
                }
                line.startsWith("> ") -> { closeList(); out.append("<p>").append(inline(line.drop(2))).append("</p>") }
                else -> { closeList(); out.append("<p>").append(inline(line)).append("</p>") }
            }
        }
        closeList()
        return out.toString().replace(Regex("<p>\\s*</p>|<li>\\s*</li>|<p class=\"cl-sub\">\\s*</p>"), "")
    }

    fun toPlain(markdown: String): String =
        markdown.replace(MENTION, "").replace(CUSTOM_EMOJI, "").replace(TIMESTAMP, "").replace(LINK) { it.groupValues[1] }
            .replace("||", "").replace("**", "").replace("__", "").replace("~~", "").replace("`", "")
            .lines().joinToString("\n") { it.trim().removePrefix("-# ").removePrefix("### ").removePrefix("## ").removePrefix("# ") }
            .trim()

    private fun inline(text: String): String {
        var s = escape(text.trim())
        s = s.replace(Regex("`([^`]+)`"), "<code>$1</code>")
        s = s.replace(Regex("\\*\\*(.+?)\\*\\*"), "<strong>$1</strong>")
        s = s.replace(Regex("__(.+?)__"), "<u>$1</u>")
        s = s.replace(Regex("~~(.+?)~~"), "<s>$1</s>")
        s = s.replace(Regex("(?<![\\w*])\\*([^*\\s][^*]*?)\\*(?![\\w*])"), "<em>$1</em>")
        return s.trim()
    }

    private fun escape(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")
}
