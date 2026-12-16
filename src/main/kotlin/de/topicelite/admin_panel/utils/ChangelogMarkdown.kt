package de.topicelite.admin_panel.utils

import org.springframework.stereotype.Component

/**
 * Rendert die **Changelog-Texte** in eine kleine, feste Teilmenge von HTML.
 *
 * Hintergrund: `changelog/list.html` gab den Text bis v1.49.4 per `th:text` aus — damit stand
 * `**fett**` wörtlich auf der Seite. Geschrieben werden die Einträge aber seit jeher in Markdown
 * (auch die per SQL nachgetragenen), weil sie lang sind und Zwischenüberschriften brauchen.
 *
 * > ⚠️ **Die Reihenfolge ist die Sicherheit:** Erst wird der komplette Text HTML-escaped, danach
 * > werden die erlaubten Auszeichnungen wieder eingesetzt. Nie umgekehrt — sonst käme über einen
 * > Changelog-Text beliebiges HTML/JS auf die Seite. Changelogs darf zwar nur `administrator`
 * > anlegen, aber `th:utext` ohne vorheriges Escaping wäre trotzdem eine offene Tür.
 *
 * Bewusst **kein** Markdown-Framework: gebraucht werden drei Auszeichnungen, und jede zusätzliche
 * Abhängigkeit müsste mitgepflegt werden. Discord-Markdown (Mentions, Codeblöcke, Headings) bleibt
 * in `TicketTranscriptService` — das hängt an JDA und hat hier nichts zu suchen.
 *
 * Zeilenumbrüche werden **nicht** zu `<br>`: `.cl-body` hat `white-space: pre-line`, das erledigt
 * sie bereits. Beides zusammen ergäbe doppelte Abstände.
 */
@Component("changelogMarkdown")
class ChangelogMarkdown {

    fun toHtml(text: String?): String {
        if (text.isNullOrBlank()) return ""

        // Inline-Code zuerst herausziehen: sein Inhalt darf nicht als Markdown gelesen werden.
        // Der Platzhalter traegt keine Sonderzeichen und keine Leerzeichen — er muss das Escaping
        // unveraendert ueberstehen und darf die Abstaende ringsum nicht verschieben.
        val code = mutableListOf<String>()
        var out = Regex("`([^`\\n]+)`").replace(text) { m ->
            code.add(escapeHtml(m.groupValues[1]))
            "INLINECODE${code.size - 1}X"
        }

        out = escapeHtml(out)

        // Fett vor kursiv — sonst frisst die Kursiv-Regel die Sternchen von `**`.
        out = Regex("\\*\\*(.+?)\\*\\*").replace(out) { m -> "<strong>${m.groupValues[1]}</strong>" }
        out = Regex("(?<![*])\\*(?![*])(.+?)(?<![*])\\*(?![*])").replace(out) { m -> "<em>${m.groupValues[1]}</em>" }

        // Aufzaehlungen: im Panel-Editor tippt man "- ", die Bestandseintraege nutzen bereits "•".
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
