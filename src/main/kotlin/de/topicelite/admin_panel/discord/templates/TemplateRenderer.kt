package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.i18n.UiMessage
import java.time.Instant

/**
 * Checks and fills [MessageTemplate]s. Pure logic without Spring or JDA, so the rules are unit-tested
 * and `static/js/discord-preview.js` can mirror them for the preview.
 *
 * Rule for optional values: a line in which a placeholder stays empty is left out as a whole, so
 * `**Bis:** {until}` disappears for a permanent ban instead of showing a bare label.
 */
object TemplateRenderer {
    private val TOKEN = Regex("\\{([a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*)*)}")
    private val COLOR = Regex("#[0-9a-fA-F]{6}")
    private val HTTP_URL = Regex("https?://\\S+")

    fun placeholdersIn(text: String): Set<String> = TOKEN.findAll(text).map { it.groupValues[1] }.toSet()

    /** Problems that keep [template] from being saved, as messages for the settings page (`template.problem.*`); empty = fine. */
    fun problems(template: MessageTemplate, allowed: Set<String>): List<UiMessage> = buildList {
        val unknown = template.texts().flatMap(::placeholdersIn).distinct().filter { it !in allowed }
        if (unknown.isNotEmpty()) add(UiMessage("template.problem.unknown-placeholders", unknown.joinToString(", ") { "{$it}" }))
        if (!COLOR.matches(template.color)) add(UiMessage("template.problem.color"))
        if (template.title.isBlank() && template.description.isBlank()) add(UiMessage("template.problem.empty"))
        tooLong(FIELD_AUTHOR, template.authorName, MessageTemplate.AUTHOR_MAX)?.let(::add)
        tooLong(FIELD_TITLE, template.title, MessageTemplate.TITLE_MAX)?.let(::add)
        tooLong(FIELD_TEXT, template.description, MessageTemplate.DESCRIPTION_MAX)?.let(::add)
        tooLong(FIELD_FOOTER, template.footerText, MessageTemplate.FOOTER_MAX)?.let(::add)
        addressProblem(FIELD_THUMBNAIL, template.thumbnailUrl)?.let(::add)
        addressProblem(FIELD_IMAGE, template.imageUrl)?.let(::add)
    }

    fun render(template: MessageTemplate, values: Map<String, String>, now: Instant = Instant.now()): RenderedMessage {
        return RenderedMessage(
            author = fill(template.authorName, values),
            title = fill(template.title, values),
            description = fill(template.description, values).trim('\n'),
            color = template.color.removePrefix("#").toIntOrNull(16) ?: DEFAULT_COLOR_VALUE,
            thumbnailUrl = address(template.thumbnailUrl, values),
            imageUrl = address(template.imageUrl, values),
            footerText = fill(template.footerText, values),
            timestamp = if (template.footerTimestamp) now else null,
        )
    }

    /** Replaces the placeholders of [text] in one pass; lines with an empty placeholder are dropped. */
    fun fill(text: String, values: Map<String, String>): String {
        if (!text.contains('{')) return text
        return text.lines()
            .filter { line -> placeholdersIn(line).all { !values[it].isNullOrBlank() } }
            .joinToString("\n") { line -> TOKEN.replace(line) { values[it.groupValues[1]].orEmpty() } }
    }

    private fun address(raw: String, values: Map<String, String>): String? =
        fill(raw.trim(), values).trim().takeIf { HTTP_URL.matches(it) }

    private fun tooLong(field: String, text: String, max: Int): UiMessage? =
        if (text.length > max) UiMessage("template.problem.too-long", UiMessage(field), text.length.toString(), max.toString()) else null

    /** An address is empty, an `http(s)` URL or starts with a placeholder such as `{panel.logo}`. */
    private fun addressProblem(field: String, raw: String): UiMessage? {
        val text = raw.trim()
        return when {
            text.length > MessageTemplate.URL_MAX -> UiMessage("template.problem.address-too-long", UiMessage(field), MessageTemplate.URL_MAX.toString())
            text.isEmpty() || text.startsWith("{") || HTTP_URL.matches(text) -> null
            else -> UiMessage("template.problem.address", UiMessage(field))
        }
    }

    private const val DEFAULT_COLOR_VALUE = 0x5865F2

    // Field names in the problems; the editor labels its fields with the same messages
    private const val FIELD_AUTHOR = "template.field.author"
    private const val FIELD_TITLE = "template.field.title"
    private const val FIELD_TEXT = "template.field.text"
    private const val FIELD_FOOTER = "template.field.footer"
    private const val FIELD_THUMBNAIL = "template.field.thumbnail"
    private const val FIELD_IMAGE = "template.field.image"
}
