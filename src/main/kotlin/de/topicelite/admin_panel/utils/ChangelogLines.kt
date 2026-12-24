package de.topicelite.admin_panel.utils

import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component

/**
 * Changelog text of a deploy request or changelog line: **one point per line**, stored as one text field
 * with line breaks. Each line becomes its own point in the Discord post, on the website and in the lists;
 * a single-line text is exactly one point.
 *
 * A leading `- `, `* ` or `• ` is removed because the points get a bullet when shown anyway. Blank lines
 * are dropped.
 */
object ChangelogLines {
    const val MAX_POINTS = 10
    const val MAX_POINT_LENGTH = 200

    private val BULLET = Regex("^[-*•]\\s+")

    fun points(text: String?): List<String> =
        text.orEmpty().lines().map { it.trim().replace(BULLET, "").trim() }.filter { it.isNotEmpty() }

    /** The text as stored: one point per line, without bullets and blank lines. */
    fun clean(text: String?): String = points(text).joinToString("\n")

    /** What is wrong with the text, `null` = fine. */
    fun problemMessage(text: String?): UiMessage? {
        val points = points(text)
        return when {
            points.isEmpty() -> UiMessage("deploy.changelog.problem.empty")
            points.size > MAX_POINTS -> UiMessage("deploy.changelog.problem.too-many", MAX_POINTS, points.size)
            else -> points.indexOfFirst { it.length > MAX_POINT_LENGTH }.takeIf { it >= 0 }?.let {
                UiMessage("deploy.changelog.problem.too-long", it + 1, points[it].length, MAX_POINT_LENGTH)
            }
        }
    }

    /** Like [problemMessage], but an unchanged old text (up to 500 characters in one line) passes. */
    fun problemMessage(text: String?, previous: String?): UiMessage? =
        if (!previous.isNullOrBlank() && clean(text) == clean(previous)) null else problemMessage(text)

    /** Single-line form, e.g. for Plane comments. */
    fun inline(text: String?): String = points(text).joinToString(" · ")
}

/** For the templates: `${@changelogLines.points(text)}` (Thymeleaf restricts `T(…)`). */
@Component("changelogLines")
class ChangelogLinesView {
    fun points(text: String?): List<String> = ChangelogLines.points(text)
}
