package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.HexColor
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.section.Section
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.thumbnail.Thumbnail
import java.awt.Color
import java.time.Duration
import java.time.OffsetDateTime
import kotlin.math.abs

/**
 * Formatierung der Discord-Logs: Audit-Log-Änderungen, Rechte-Diffs, Dauern und der Aufbau eines
 * Log-Eintrags als Components-V2-Container.
 *
 * Alles außer [render]/[renderTest] ist rein (keine JDA-Verbindung, kein Spring) und in
 * `DiscordLogFormatterTest` abgedeckt.
 */
object DiscordLogFormatter {

    /** Maximal je Zeile eines Eintrags. */
    const val MAX_LINE = 1000

    /** Maximal je Einzelwert einer Audit-Änderung. */
    const val MAX_VALUE = 300

    /** Maximal je Eintrag (Titel + Zeilen) — fünf Einträge müssen unter 4000 Zeichen bleiben. */
    const val MAX_BODY = 3000

    private const val MAX_TITLE = 200
    /** Grau, unabhängig von jedem Ereignistyp. */
    private const val TEST_COLOR = 0x95A5A6

    private const val MINUTES_PER_DAY = 1_440L
    private const val MINUTES_PER_YEAR = 365 * MINUTES_PER_DAY
    private const val SECONDS_PER_HOUR = 3_600L
    private const val SECONDS_PER_DAY = 86_400L

    /**
     * Wandelt die Änderungen eines Audit-Log-Eintrags (Schlüssel → alt/neu) in Zeilen
     * „**Label:** alt → neu" um. Unveränderte Werte fallen weg, unbekannte Schlüssel erscheinen roh.
     * Rechte-Bitfelder werden als Rechte-Diff, Kanal-/Nutzer-IDs als Erwähnung ausgegeben.
     */
    fun auditChangeLines(bot: BotTexts, changes: Map<String, Pair<Any?, Any?>>): List<String> {
        val order = DiscordLogLabels.KEY_ORDER
        return changes.entries
            .filter { it.key != "id" }
            .sortedWith(compareBy<Map.Entry<String, Pair<Any?, Any?>>>(
                { order.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } },
                { it.key },
            ))
            .mapNotNull { (key, values) -> changeLine(bot, key, values.first, values.second) }
    }

    private fun changeLine(bot: BotTexts, key: String, old: Any?, new: Any?): String? {
        val label = DiscordLogLabels.keyLabel(bot, key) ?: key
        if (key in DiscordLogLabels.PERMISSION_KEYS) {
            val diff = permissionDiff(bot, toLong(old), toLong(new))
            if (diff.isEmpty()) return null
            return truncate("**$label:** ${diff.joinToString(" · ")}", MAX_LINE)
        }
        if (key.endsWith("_hash")) {
            return when {
                isEmptyValue(old) && isEmptyValue(new) -> null
                isEmptyValue(old) -> "**$label:** " + bot.get("bot.logs.value.set")
                isEmptyValue(new) -> "**$label:** " + bot.get("bot.logs.value.removed")
                old.toString() == new.toString() -> null
                else -> "**$label:** " + bot.get("bot.logs.value.changed")
            }
        }
        if (key == "\$add" || key == "\$remove") {
            val value = new ?: old
            if (isEmptyValue(value)) return null
            return truncate("**$label:** ${formatValue(bot, key, value)}", MAX_LINE)
        }
        val o = formatValue(bot, key, old)
        val n = formatValue(bot, key, new)
        return when {
            isEmptyValue(old) && isEmptyValue(new) -> null
            o == n -> null
            isEmptyValue(old) -> truncate("**$label:** $n", MAX_LINE)
            isEmptyValue(new) -> truncate("**$label:** $o → —", MAX_LINE)
            else -> truncate("**$label:** $o → $n", MAX_LINE)
        }
    }

    /** Ein Einzelwert, schon gekürzt auf [MAX_VALUE]. */
    fun formatValue(bot: BotTexts, key: String, value: Any?): String {
        val text = when {
            value == null -> "—"
            value is Boolean -> bot.get(if (value) "bot.logs.value.yes" else "bot.logs.value.no")
            key in DiscordLogLabels.CHANNEL_KEYS -> toLong(value)?.takeIf { it != 0L }?.let { "<#$it>" } ?: "—"
            key in DiscordLogLabels.USER_KEYS -> toLong(value)?.takeIf { it != 0L }?.let { "<@$it>" } ?: "—"
            key == "color" -> toLong(value)?.let { HexColor.of(it.toInt()) } ?: value.toString()
            key == "rate_limit_per_user" || key == "default_thread_rate_limit_per_user" ->
                toLong(value)?.let { if (it == 0L) bot.get("bot.logs.value.off") else "$it s" } ?: value.toString()
            key == "bitrate" -> toLong(value)?.let { "${it / 1000} kbit/s" } ?: value.toString()
            key == "user_limit" || key == "max_uses" -> toLong(value)?.let { if (it == 0L) bot.get("bot.logs.value.unlimited") else "$it" } ?: value.toString()
            key == "max_age" -> toLong(value)?.let { if (it == 0L) bot.get("bot.logs.value.unlimited") else seconds(bot, it) } ?: value.toString()
            key == "afk_timeout" -> toLong(value)?.let { seconds(bot, it) } ?: value.toString()
            key == "auto_archive_duration" -> toLong(value)?.let { bot.get("bot.logs.duration.minutes", it) } ?: value.toString()
            key in DiscordLogLabels.ROLE_LIST_KEYS && value is List<*> -> value.joinToString(", ") { roleRef(it) }.ifEmpty { "—" }
            value is List<*> -> listValue(bot, value)
            value is Map<*, *> -> value["name"]?.toString() ?: bot.get("bot.logs.value.fields", value.size)
            value is String -> value.ifEmpty { "—" }
            else -> value.toString()
        }
        return truncate(text, MAX_VALUE)
    }

    private fun roleRef(item: Any?): String = when (item) {
        is Map<*, *> -> item["id"]?.toString()?.let { "<@&$it>" } ?: item["name"]?.toString() ?: "?"
        null -> "?"
        else -> toLong(item)?.let { "<@&$it>" } ?: item.toString()
    }

    private fun listValue(bot: BotTexts, list: List<*>): String {
        if (list.isEmpty()) return "—"
        if (list.all { it is Map<*, *> }) {
            val names = list.mapNotNull { (it as Map<*, *>)["name"]?.toString() }
            return if (names.size == list.size) names.joinToString(", ") else bot.get("bot.logs.value.entries", list.size)
        }
        return list.joinToString(", ")
    }

    private fun seconds(bot: BotTexts, value: Long): String = when {
        value % SECONDS_PER_DAY == 0L -> bot.get("bot.logs.duration.days", value / SECONDS_PER_DAY)
        value % SECONDS_PER_HOUR == 0L -> bot.get("bot.logs.duration.hours", value / SECONDS_PER_HOUR)
        value % 60 == 0L -> bot.get("bot.logs.duration.minutes", value / 60)
        else -> "$value s"
    }

    private fun isEmptyValue(value: Any?): Boolean =
        value == null || (value is String && value.isEmpty()) || (value is Collection<*> && value.isEmpty())

    private fun toLong(value: Any?): Long? = when (value) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull()
        else -> null
    }

    /**
     * Rechte-Unterschied zweier Bitfelder: „+ Name" für hinzugekommene, „− Name" für entfallene Rechte,
     * in der Reihenfolge des `Permission`-Enums.
     */
    fun permissionDiff(bot: BotTexts, old: Long?, new: Long?): List<String> {
        val before = Permission.getPermissions(old ?: 0L)
        val after = Permission.getPermissions(new ?: 0L)
        val added = after.filter { it !in before }.map { "+ ${permissionName(bot, it)}" }
        val removed = before.filter { it !in after }.map { "− ${permissionName(bot, it)}" }
        return (added + removed).distinct()
    }

    fun permissionName(bot: BotTexts, permission: Permission): String = DiscordLogLabels.permissionName(bot, permission) ?: permission.getName()

    /** Dauer zwischen zwei Zeitpunkten, gröbste Einheit plus die nächste, z. B. „3 Tage 4 Std.". */
    fun duration(bot: BotTexts, from: OffsetDateTime, to: OffsetDateTime): String {
        val minutes = abs(Duration.between(from, to).seconds) / 60
        if (minutes < 1) return bot.get("bot.logs.duration.under-a-minute")
        val years = minutes / MINUTES_PER_YEAR
        val days = (minutes % MINUTES_PER_YEAR) / MINUTES_PER_DAY
        val hours = (minutes % MINUTES_PER_DAY) / 60
        val mins = minutes % 60
        val parts = listOf(
            bot.get("bot.logs.duration.years", years),
            bot.get("bot.logs.duration.days", days),
            bot.get("bot.logs.duration.hours", hours),
            bot.get("bot.logs.duration.minutes", mins),
        )
        val values = listOf(years, days, hours, mins)
        val first = values.indexOfFirst { it > 0 }
        return if (first + 1 < values.size && values[first + 1] > 0) "${parts[first]} ${parts[first + 1]}" else parts[first]
    }

    /** Kürzt auf höchstens [max] Zeichen, mit „…" am Ende, wenn gekürzt wurde. */
    fun truncate(s: String, max: Int): String = when {
        max <= 0 -> ""
        s.length <= max -> s
        max == 1 -> "…"
        else -> s.take(max - 1) + "…"
    }

    /** Entschärft ``` — Nutzerinhalt darf keinen Codeblock öffnen oder schließen. */
    fun codeBlockSafe(content: String): String = content.replace("```", "`​`​`")

    /** Nutzerinhalt als Zitat („> "-Zeilen), gekürzt auf [max] Zeichen. */
    fun quote(bot: BotTexts, content: String, max: Int = 900): String {
        if (content.isBlank()) return "> " + bot.get("bot.logs.value.empty")
        return truncate(codeBlockSafe(content), max).lines().joinToString("\n") { "> $it" }
    }

    /** Text in Inline-Code; Backticks im Text würden ihn sonst beenden. */
    fun code(text: String): String = "`" + text.replace("`", "ˋ").ifEmpty { " " } + "`"

    /** „<@id> · `name` · `id`" — Standardzeile für ein Mitglied. */
    fun userLine(id: Long, name: String?): String =
        if (name.isNullOrBlank()) "<@$id> · ${code(id.toString())}" else "<@$id> · ${code(name)} · ${code(id.toString())}"

    /** Ein fertig gerenderter Eintrag samt der Werte, die der Dispatcher für die Limits braucht. */
    class RenderedEntry(val container: Container, val textLength: Int, val componentCount: Int)

    /**
     * Baut einen Eintrag als eigenen Container mit Akzentfarbe des Typs:
     * `Section(Thumbnail, "### Titel\nZeilen")` oder `TextDisplay`, optional „Im Panel öffnen",
     * Fußzeile „-# Kategorie · Auslöser · ID · Zeit".
     */
    fun render(bot: BotTexts, entry: DiscordLogEntry, domain: String, epochSecond: Long): RenderedEntry {
        val body = body(entry)
        val footer = footer(bot, entry, epochSecond)

        val children = mutableListOf<ContainerChildComponent>()
        var components = 1 // der Container selbst
        val thumb = entry.thumbnailUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        if (thumb != null) {
            children += Section.of(Thumbnail.fromUrl(thumb), TextDisplay.of(body))
            components += 3
        } else {
            children += TextDisplay.of(body)
            components += 1
        }
        val base = domain.trim().trimEnd('/')
        val path = entry.panelPath
        if (path != null && (base.startsWith("https://") || base.startsWith("http://"))) {
            children += ActionRow.of(Button.link(base + path, bot.get("bot.logs.open-in-panel")))
            components += 2
        }
        children += TextDisplay.of(footer)
        components += 1

        return RenderedEntry(
            Container.of(children).withAccentColor(Color(entry.type.color)),
            body.length + footer.length,
            components,
        )
    }

    private fun body(entry: DiscordLogEntry): String = truncate(
        buildString {
            append("### ").append(truncate(entry.title, MAX_TITLE))
            entry.lines.filter { it.isNotBlank() }.forEach { append('\n').append(truncate(it, MAX_LINE)) }
        },
        MAX_BODY,
    )

    private fun footer(bot: BotTexts, entry: DiscordLogEntry, epochSecond: Long): String = buildString {
        append("-# ").append(entry.type.category.label(bot))
        append(" · ").append(bot.get("bot.logs.footer.actor", entry.actorId?.let { "<@$it>" } ?: bot.get("bot.logs.value.unknown")))
        entry.targetUserId?.let { append(" · ID ").append(it) }
        append(" · <t:").append(epochSecond).append(":f>")
    }

    /** Der Test-Eintrag aus dem Panel — unabhängig von jedem Ereignistyp. */
    fun renderTest(bot: BotTexts, editorName: String, epochSecond: Long): Container =
        Container.of(
            TextDisplay.of("### " + bot.get("bot.logs.test.title") + "\n" + bot.get("bot.logs.test.body", editorName)),
            TextDisplay.of("-# " + bot.get("bot.logs.test.footer") + " · <t:$epochSecond:f>"),
        ).withAccentColor(Color(TEST_COLOR))
}
