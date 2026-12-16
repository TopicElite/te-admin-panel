package de.topicelite.admin_panel.utils

import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Zerlegt einen gesendeten Changelog-Post (Discord-Markdown) in Datum, Bereiche und Zeilen mit Art
 * der Änderung. Der Text jeder Zeile bleibt, wie er gesendet wurde. Wegfallen nur die Discord-Teile:
 * Überschrift, „Folgende Änderungen wurden gemacht“, Legende, Fußzeile mit Rollen-Ping.
 */
object ChangelogPostParser {
    data class Item(val type: String?, val label: String?, val html: String)
    data class Group(val key: String, val name: String, val items: List<Item>)
    data class Parsed(
        val date: LocalDate?,
        val time: String?,
        val groups: List<Group>,
        val notes: List<String>,
    )

    private val TITLE_DATE = Regex("(\\d{2}\\.\\d{2}\\.\\d{4})(?:\\s*/\\s*(\\d{1,2})\\s*Uhr)?")
    private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val LEADING_SYMBOLS = Regex("^[\\p{So}\\p{Sk}\\u200d\\ufe0f\\s]+")

    private val SIGNATURE = Regex("^.+ \\| Dev-Team", RegexOption.IGNORE_CASE)

    val TYPE_LABELS = mapOf(
        DeployChangeType.NEW to "Neu",
        DeployChangeType.CHANGED to "Angepasst",
        DeployChangeType.FIX to "Fix",
        DeployChangeType.REMOVED to "Entfernt",
    )

    private fun base(emoji: String) = emoji.replace("️", "")

    fun parse(markdown: String): Parsed {
        var date: LocalDate? = null
        var time: String? = null
        val groups = mutableListOf<Pair<String, MutableList<Item>>>()
        val names = mutableMapOf<String, String>()
        val notes = mutableListOf<String>()
        var current: String? = null

        markdown.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            when {
                line.startsWith("# ") -> TITLE_DATE.find(line)?.let { m ->
                    date = runCatching { LocalDate.parse(m.groupValues[1], DATE_FORMAT) }.getOrNull()
                    time = m.groupValues[2].takeIf { it.isNotBlank() }?.let { "${it.padStart(2, '0')} Uhr" }
                }
                line.startsWith("-# ") || isBoilerplate(line) -> Unit
                line.startsWith("## ") -> Unit
                line.startsWith("### ") -> {
                    val name = line.removePrefix("### ").replace(LEADING_SYMBOLS, "").trim()
                    val key = DeployCategory.entries.firstOrNull { name.equals(it.displayName, ignoreCase = true) }?.name
                        ?: name.uppercase()
                    names[key] = DeployCategory.entries.firstOrNull { it.name == key }?.displayName ?: name
                    if (groups.none { it.first == key }) groups += key to mutableListOf()
                    current = key
                }
                line.startsWith("- ") || line.startsWith("* ") || startsWithType(line) -> {
                    val body = if (startsWithType(line)) line else line.drop(2).trim()
                    val type = DeployChangeType.entries.firstOrNull { base(body).startsWith(base(it.emoji)) }
                    val text = body.replace(LEADING_SYMBOLS, "").trim()
                    if (text.isBlank()) return@forEach
                    val key = current ?: "ALLGEMEIN".also {
                        if (groups.none { g -> g.first == it }) { groups += it to mutableListOf(); names[it] = "Allgemein" }
                        current = it
                    }
                    val list = groups.first { it.first == key }.second
                    val item = Item(type?.name, type?.let { TYPE_LABELS[it] }, DiscordWebMarkdown.inlineHtml(text))
                    if (list.none { it.html == item.html && it.type == item.type }) list += item
                }
                else -> notes += DiscordWebMarkdown.inlineHtml(line)
            }
        }
        return Parsed(date, time, groups.filter { it.second.isNotEmpty() }.map { Group(it.first, names[it.first] ?: it.first, it.second) }, notes)
    }

    private fun startsWithType(line: String): Boolean =
        DeployChangeType.entries.any { base(line).startsWith(base(it.emoji)) }

    private fun isBoilerplate(line: String): Boolean {
        val plain = DiscordWebMarkdown.toPlain(line)
        return plain.startsWith("Folgende Änderungen", ignoreCase = true) ||
            (plain.contains("Hinzugefügt") && plain.contains("|")) ||
            SIGNATURE.containsMatchIn(plain) ||
            plain.isBlank()
    }
}
