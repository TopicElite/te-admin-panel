package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto

/** Titel eines gesendeten Embeds in der Liste: selbst eingegeben oder aus der ersten Textzeile abgeleitet. */
internal object SentEmbedTitles {
    const val NO_TEXT = "(ohne Text)"
    private const val CUSTOM_MAX = 200
    private const val DERIVED_MAX = 80

    private val headingPrefix = Regex("""^(#{1,3}|-#|>{1,3})\s+""")
    private val customEmoji = Regex("""<a?:\w+:\d+>""")
    private val inlineMarkdown = Regex("""\*\*|__|~~|\|\||`""")
    private val whitespace = Regex("""\s+""")

    /** Erste nicht-leere Textzeile ohne Markdown-Überschrift, auf [DERIVED_MAX] Zeichen gekürzt. */
    fun derive(payload: EmbedPayloadDto): String {
        val text = payload.components
            .filter { it.type == "text" || it.type == "section" }
            .firstNotNullOfOrNull { it.content?.takeIf { c -> c.isNotBlank() } }
            ?: return NO_TEXT
        val line = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return NO_TEXT
        val stripped = plain(line.replace(headingPrefix, "")).ifEmpty { line }
        return if (stripped.length > DERIVED_MAX) stripped.take(DERIVED_MAX - 1).trimEnd() + "…" else stripped
    }

    /** Inline-Markdown und Custom-Emojis `<:name:id>` raus — der Titel ist reiner Text. */
    fun plain(text: String): String = text
        .replace(customEmoji, "")
        .replace(inlineMarkdown, "")
        .replace(whitespace, " ")
        .trim()

    /**
     * Ältere abgeleitete Titel enthalten noch Markdown (`**…**`), deshalb der Vergleich über [plain].
     */
    fun isDerived(currentTitle: String, storedPayload: EmbedPayloadDto): Boolean =
        currentTitle.isBlank() || plain(currentTitle) == derive(storedPayload)

    /**
     * Ein mitgeschickter Titel gewinnt. Ohne (`null`) bleibt ein früher eingegebener Titel erhalten,
     * ein abgeleiteter wird neu abgeleitet. Ein leerer String setzt bewusst auf die erste Textzeile
     * zurück. Der Builder füllt das Titelfeld beim Bearbeiten vor: kommt der abgeleitete Titel
     * unverändert zurück, bleibt er abgeleitet (sonst friert er beim ersten Speichern ein).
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
