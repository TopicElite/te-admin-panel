package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto

/** Title of a sent embed in the list: entered by hand or derived from the first text line. */
internal object SentEmbedTitles {
    const val NO_TEXT = "(ohne Text)"
    private const val CUSTOM_MAX = 200
    private const val DERIVED_MAX = 80

    private val headingPrefix = Regex("""^(#{1,3}|-#|>{1,3})\s+""")
    private val customEmoji = Regex("""<a?:\w+:\d+>""")
    private val inlineMarkdown = Regex("""\*\*|__|~~|\|\||`""")
    private val whitespace = Regex("""\s+""")

    /** First non-blank text line without a Markdown heading, cut to [DERIVED_MAX] characters. */
    fun derive(payload: EmbedPayloadDto): String {
        val text = payload.components
            .filter { it.type == "text" || it.type == "section" }
            .firstNotNullOfOrNull { it.content?.takeIf { c -> c.isNotBlank() } }
            ?: return NO_TEXT
        val line = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return NO_TEXT
        val stripped = plain(line.replace(headingPrefix, "")).ifEmpty { line }
        return if (stripped.length > DERIVED_MAX) stripped.take(DERIVED_MAX - 1).trimEnd() + "…" else stripped
    }

    /** Strips inline Markdown and custom emojis `<:name:id>`; the title is plain text. */
    fun plain(text: String): String = text
        .replace(customEmoji, "")
        .replace(inlineMarkdown, "")
        .replace(whitespace, " ")
        .trim()

    /** Older derived titles still contain Markdown (`**…**`), hence the comparison via [plain]. */
    fun isDerived(currentTitle: String, storedPayload: EmbedPayloadDto): Boolean =
        currentTitle.isBlank() || plain(currentTitle) == derive(storedPayload)

    /**
     * A submitted title wins. Without one (`null`) a title entered earlier is kept and a derived one is
     * derived again. An empty string deliberately resets to the first text line. The builder prefills the
     * title field when editing: if the derived title comes back unchanged, it stays derived (otherwise it
     * would freeze on the first save).
     */
    fun resolve(currentTitle: String, wasDerived: Boolean, requested: String?, payload: EmbedPayloadDto): String {
        val custom = requested?.trim()?.takeIf { it.isNotEmpty() }?.take(CUSTOM_MAX)
            ?.takeUnless { wasDerived && (it == currentTitle || it == plain(currentTitle)) }
        return when {
            custom != null -> custom
            requested == null && !wasDerived -> currentTitle
            else -> derive(payload)
        }
    }
}
