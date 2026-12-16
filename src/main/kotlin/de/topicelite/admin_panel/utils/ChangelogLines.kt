package de.topicelite.admin_panel.utils

import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component

/**
 * Changelog-Text einer Deploy-Anfrage bzw. Changelog-Zeile: **ein Punkt je Zeile** (seit 1.97.0).
 * Gespeichert wird weiter ein Textfeld mit Zeilenumbrüchen. Jede Zeile wird im Discord-Post, auf der
 * Website und in den Listen ein eigener Punkt, alte einzeilige Texte sind damit genau ein Punkt.
 *
 * Ein vorangestelltes `- `, `* ` oder `• ` wird entfernt, weil die Punkte beim Anzeigen ohnehin
 * ein Aufzählungszeichen bekommen. Leere Zeilen fallen weg.
 */
object ChangelogLines {
    const val MAX_POINTS = 10
    const val MAX_POINT_LENGTH = 200

    private val BULLET = Regex("^[-*•]\\s+")

    fun points(text: String?): List<String> =
        text.orEmpty().lines().map { it.trim().replace(BULLET, "").trim() }.filter { it.isNotEmpty() }

    /** Text so, wie er gespeichert wird: ein Punkt je Zeile, ohne Aufzählungszeichen und Leerzeilen. */
    fun clean(text: String?): String = points(text).joinToString("\n")

    /** Fehlertext (deutsch, für die API und die Inventar-Seiten), `null` = in Ordnung. Panel-Seiten: [problemMessage]. */
    fun problem(text: String?): String? {
        val points = points(text)
        return when {
            points.isEmpty() -> "Changelog-Text darf nicht leer sein."
            points.size > MAX_POINTS -> "Höchstens $MAX_POINTS Punkte, es sind ${points.size}."
            else -> points.indexOfFirst { it.length > MAX_POINT_LENGTH }.takeIf { it >= 0 }?.let {
                "Punkt ${it + 1} hat ${points[it].length} Zeichen, erlaubt sind $MAX_POINT_LENGTH."
            }
        }
    }

    /** [problem] for the panel pages, in the language of the request. */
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

    /** [problemMessage] with the exception of [problem] for an unchanged old text. */
    fun problemMessage(text: String?, previous: String?): UiMessage? =
        if (!previous.isNullOrBlank() && clean(text) == clean(previous)) null else problemMessage(text)

    /** Wie [problem], aber ein unveränderter Alttext (vor 1.97.0 bis 500 Zeichen in einer Zeile) geht durch. */
    fun problem(text: String?, previous: String?): String? =
        if (!previous.isNullOrBlank() && clean(text) == clean(previous)) null else problem(text)

    /** Einzeilige Kurzform, z. B. für Plane-Kommentare. */
    fun inline(text: String?): String = points(text).joinToString(" · ")
}

/** Für die Templates: `${@changelogLines.points(text)}` (Thymeleaf erlaubt `T(…)` nur eingeschränkt). */
@Component("changelogLines")
class ChangelogLinesView {
    fun points(text: String?): List<String> = ChangelogLines.points(text)
}
