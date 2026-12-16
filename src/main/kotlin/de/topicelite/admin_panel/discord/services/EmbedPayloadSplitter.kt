package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto

/**
 * Verteilt einen Payload auf mehrere Nachrichten, wenn Discords Grenzen je Nachricht nicht reichen
 * (4000 Zeichen Text über alle Text-Displays, 40 Komponenten samt Container).
 */
internal object EmbedPayloadSplitter {
    /** Mit Reserve, weil Discord manche Markdown-Zeichen anders zählt als Kotlin. */
    const val MAX_TEXT_PER_MESSAGE = 3800
    const val MAX_CHILDREN_PER_MESSAGE = 35

    /**
     * Zu lange Text-Blöcke werden an Zeilengrenzen geteilt, danach wird gierig gepackt. Trenner am
     * Anfang oder Ende eines Teils fallen weg — sie trennen dort nichts mehr.
     */
    fun split(payload: EmbedPayloadDto): List<EmbedPayloadDto> {
        val parts = pack(payload.components.flatMap(::splitLongText))
        return parts
            .map { part -> part.dropLastWhile { it.type == "separator" } }
            .filter { it.isNotEmpty() }
            .map { payload.copy(components = it) }
            .ifEmpty { listOf(payload) }
    }

    private fun splitLongText(component: EmbedComponentDto): List<EmbedComponentDto> =
        if (component.type == "text" && (component.content?.length ?: 0) > MAX_TEXT_PER_MESSAGE) {
            splitText(component.content!!).map { component.copy(content = it) }
        } else listOf(component)

    private fun pack(pieces: List<EmbedComponentDto>): List<List<EmbedComponentDto>> {
        val parts = mutableListOf<MutableList<EmbedComponentDto>>(mutableListOf())
        var text = 0
        var count = 0
        for (piece in pieces) {
            val pieceText = textLength(piece)
            val pieceCount = componentCount(piece)
            if (parts.last().isNotEmpty() && (text + pieceText > MAX_TEXT_PER_MESSAGE || count + pieceCount > MAX_CHILDREN_PER_MESSAGE)) {
                parts += mutableListOf<EmbedComponentDto>()
                text = 0
                count = 0
            }
            if (parts.last().isEmpty() && piece.type == "separator") continue
            parts.last() += piece
            text += pieceText
            count += pieceCount
        }
        return parts
    }

    /** An Zeilengrenzen; eine einzelne Zeile über dem Limit wird hart geschnitten. */
    private fun splitText(content: String): List<String> {
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        for (line in content.lines()) {
            line.chunked(MAX_TEXT_PER_MESSAGE).forEach { piece ->
                if (current.isNotEmpty() && current.length + 1 + piece.length > MAX_TEXT_PER_MESSAGE) {
                    chunks += current.toString()
                    current.clear()
                }
                if (current.isNotEmpty()) current.append('\n')
                current.append(piece)
            }
        }
        if (current.isNotBlank()) chunks += current.toString()
        return chunks
    }

    private fun textLength(component: EmbedComponentDto): Int =
        if (component.type == "text" || component.type == "section") component.content?.length ?: 0 else 0

    /** Section mit Bild = Section + Thumbnail + Text. */
    private fun componentCount(component: EmbedComponentDto): Int = when (component.type) {
        "section" -> if (component.thumbnailUrl.isNullOrBlank()) 1 else 3
        "image" -> 1 + (component.imageItems?.size ?: 0)
        "buttons" -> 1 + (component.buttons?.size ?: 0)
        else -> 1
    }
}
