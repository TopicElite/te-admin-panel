package de.topicelite.admin_panel.discord.templates

import java.io.Serializable
import java.time.Instant

/**
 * Look of one Discord message kind. Messages are Components V2: a container with the accent [color],
 * the [authorName] as small line above the `## title`, the [description] below it, the thumbnail
 * beside them, the image below, then what the sender adds (lists, buttons), and the footer last.
 * Every text and both addresses may contain placeholders (`{panel.name}`, …).
 *
 * Serializable because a rejected save hands it back as flash attribute, and flash attributes live
 * in the JDBC session.
 */
data class MessageTemplate(
    val authorName: String = "",
    val title: String = "",
    val description: String = "",
    val color: String = DEFAULT_COLOR,
    val thumbnailUrl: String = "",
    val imageUrl: String = "",
    val footerText: String = "",
    val footerTimestamp: Boolean = true,
) : Serializable {
    fun texts(): List<String> = listOf(authorName, title, description, thumbnailUrl, imageUrl, footerText)

    companion object {
        const val DEFAULT_COLOR = "#5865f2"
        const val AUTHOR_MAX = 256
        const val TITLE_MAX = 256
        const val DESCRIPTION_MAX = 2000
        const val URL_MAX = 512
        const val FOOTER_MAX = 512
    }
}

/** A [MessageTemplate] with its placeholders replaced, ready for Discord. */
data class RenderedMessage(
    val author: String,
    val title: String,
    val description: String,
    val color: Int,
    val thumbnailUrl: String?,
    val imageUrl: String?,
    val footerText: String,
    /** Time shown in the footer, `null` when the template has no timestamp. */
    val timestamp: Instant?,
) {
    /** Footer text and timestamp as Discord markdown, for Components V2. */
    val footer: String
        get() = listOf(footerText, timestamp?.let { "<t:${it.epochSecond}:f>" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")

    /** Author line, title and description as one Discord markdown block. */
    fun headline(): String = listOfNotNull(
        author.takeIf { it.isNotBlank() }?.let { "-# $it" },
        title.takeIf { it.isNotBlank() }?.let { "## $it" },
        description.takeIf { it.isNotBlank() },
    ).joinToString("\n")
}
