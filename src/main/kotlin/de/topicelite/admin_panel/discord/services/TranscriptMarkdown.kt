package de.topicelite.admin_panel.discord.services

/**
 * Discord-Markdown → HTML für das Ticket-Transcript. Alles Fremde läuft durch [escapeHtml];
 * Erwähnungen werden über [memberName] und [channelName] zu Namen aufgelöst.
 */
internal class TranscriptMarkdown(
    private val memberName: (Long) -> String?,
    private val channelName: (Long) -> String?,
) {
    /** Text einer normalen Nachricht (mit Spoilern). */
    fun message(raw: String): String = render(raw) { text ->
        SPOILER.replace(text) { "<span class=\"spoiler\">${it.groupValues[1]}</span>" }
    }

    /** Text eines Components-V2-`TextDisplay` (mit Überschriften und Subtext). */
    fun container(text: String): String = render(text) { escaped ->
        val headed = HEADING.replace(escaped) {
            "<strong style=\"font-size: 17px; display: block; margin-bottom: 2px;\">${it.groupValues[1]}</strong>"
        }
        SUBTEXT.replace(headed) { "<span class=\"subtext\">${it.groupValues[1]}</span>" }
    }

    /** Code wird vorab durch Platzhalter ersetzt, damit Escaping und Formatierung ihn nicht anfassen. */
    private fun render(text: String, blockFormat: (String) -> String): String {
        val codeBlocks = mutableListOf<String>()
        val inlineCode = mutableListOf<String>()
        var processed = CODE_BLOCK.replace(text) { m ->
            codeBlocks += "<pre><code>${escapeHtml(m.groupValues[1].trimEnd())}</code></pre>"
            " CODEBLOCK${codeBlocks.lastIndex} "
        }
        processed = INLINE_CODE.replace(processed) { m ->
            inlineCode += "<code>${escapeHtml(m.groupValues[1])}</code>"
            " INLINECODE${inlineCode.lastIndex} "
        }
        processed = blockFormat(escapeHtml(processed))
        processed = BOLD.replace(processed) { "<strong>${it.groupValues[1]}</strong>" }
        processed = ITALIC.replace(processed) { "<em>${it.groupValues[1]}</em>" }
        processed = USER_MENTION.replace(processed) { mention("@", it.groupValues[1], memberName) }
        processed = CHANNEL_MENTION.replace(processed) { mention("#", it.groupValues[1], channelName) }
        processed = processed.replace("\n", "<br>")
        codeBlocks.forEachIndexed { idx, block -> processed = processed.replace(" CODEBLOCK$idx ", block) }
        inlineCode.forEachIndexed { idx, code -> processed = processed.replace(" INLINECODE$idx ", code) }
        return processed
    }

    private fun mention(prefix: String, rawId: String, resolve: (Long) -> String?): String {
        val name = rawId.toLongOrNull()?.let { runCatching { resolve(it) }.getOrNull() } ?: rawId
        return "<span class=\"mention\">$prefix${escapeHtml(name)}</span>"
    }

    companion object {
        private val CODE_BLOCK = Regex("```(?:[a-zA-Z0-9+\\-]*\\n)?([\\s\\S]*?)```")
        private val INLINE_CODE = Regex("`([^`]+)`")
        private val SPOILER = Regex("\\|\\|(.+?)\\|\\|")
        private val HEADING = Regex("^#{1,3} (.+)$", RegexOption.MULTILINE)
        private val SUBTEXT = Regex("^-# (.+)$", RegexOption.MULTILINE)
        private val BOLD = Regex("\\*\\*(.+?)\\*\\*")
        private val ITALIC = Regex("(?<![*])\\*(?![*])(.+?)(?<![*])\\*(?![*])")
        private val USER_MENTION = Regex("&lt;@!?(\\d+)&gt;")
        private val CHANNEL_MENTION = Regex("&lt;#(\\d+)&gt;")

        fun escapeHtml(text: String): String = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
