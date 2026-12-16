package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.i18n.PanelLanguage
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

/**
 * The texts Discord and the game show, per language: the default contents of every [TemplateKind] and the
 * small texts senders put into placeholders (`value.*`), plus the date formats of these texts. Files:
 * `discord-templates/defaults.properties` (English, the fallback for every key) and
 * `defaults_<tag>.properties` per further [PanelLanguage] (UTF-8, read as plain properties, no MessageFormat).
 *
 * Not the interface: the panel picks the language of these texts from the **system language**
 * (`general.language`, [DiscordTemplateService.language]), never from the reader. Docs: `docs/discord.md`.
 *
 * Keys per kind: `<slug>.author`, `<slug>.title`, `<slug>.text`, `<slug>.footer` (missing = empty field).
 */
object TemplateTexts {
    const val BASE = "discord-templates/defaults"

    private val files = ConcurrentHashMap<PanelLanguage, Properties>()

    /** The file of [language] alone, without fallback (for the test that compares the languages). */
    fun own(language: PanelLanguage): Properties = files.getOrPut(language) {
        val name = if (language == PanelLanguage.DEFAULT) "$BASE.properties" else "${BASE}_${language.tag}.properties"
        Properties().apply {
            TemplateTexts::class.java.classLoader.getResourceAsStream(name)?.reader(Charsets.UTF_8)?.use(::load)
        }
    }

    /** Text of [key] in [language], English when that language lacks it, `null` when nobody has it. */
    fun find(language: PanelLanguage, key: String): String? =
        own(language).getProperty(key) ?: own(PanelLanguage.DEFAULT).getProperty(key)

    /** The default of [kind] in [language]: texts from the file, look from [TemplateKind.style]. */
    fun defaults(kind: TemplateKind, language: PanelLanguage): MessageTemplate = kind.style.copy(
        authorName = find(language, "${kind.slug}.author").orEmpty(),
        title = find(language, "${kind.slug}.title").orEmpty(),
        description = find(language, "${kind.slug}.text").orEmpty(),
        footerText = find(language, "${kind.slug}.footer").orEmpty(),
    )

    /**
     * A text for a placeholder value (`value.<name>`), with `{name}` replaced by [values]. Unknown keys come back
     * as the key, so a missing text shows instead of breaking a message.
     */
    fun value(language: PanelLanguage, key: String, values: Map<String, String> = emptyMap()): String {
        val text = find(language, "value.$key") ?: return "value.$key"
        return values.entries.fold(text) { result, (name, value) -> result.replace("{$name}", value) }
    }

    /** Sample value of [placeholder] for the preview in [language] (`sample.<name>[.<variant>]`), else the register's. */
    fun sample(language: PanelLanguage, placeholder: TemplatePlaceholder): String =
        find(language, "sample." + placeholder.descriptionKey.removePrefix("template.placeholder.")) ?: placeholder.sample

    /** A duration such as `1d 2h 5m` (`1T 2h 5m`); under a minute `0m`. */
    fun durationShort(language: PanelLanguage, minutes: Long): String {
        val total = minutes.coerceAtLeast(0)
        val days = total / (60 * 24)
        val hours = total % (60 * 24) / 60
        val rest = total % 60
        return listOfNotNull(
            unit(language, "short.day", days).takeIf { days > 0 },
            unit(language, "short.hour", hours).takeIf { hours > 0 },
            unit(language, "short.minute", rest).takeIf { rest > 0 || (days == 0L && hours == 0L) },
        ).joinToString(" ")
    }

    /**
     * A duration in words, such as `2 days, 3 hours` (`2 Tage, 3 Stunden`): days and hours, minutes only below a
     * day; [value] `duration.expired` for a negative and `duration.less-than-minute` for a shorter one.
     */
    fun durationLong(language: PanelLanguage, duration: java.time.Duration): String {
        if (duration.isNegative) return value(language, "duration.expired")
        val days = duration.toDays()
        val hours = duration.toHours() % 24
        val minutes = duration.toMinutes() % 60
        return listOfNotNull(
            countedUnit(language, "day", days).takeIf { days > 0 },
            countedUnit(language, "hour", hours).takeIf { hours > 0 },
            countedUnit(language, "minute", minutes).takeIf { minutes > 0 && days == 0L },
        ).joinToString(", ").ifEmpty { value(language, "duration.less-than-minute") }
    }

    private fun unit(language: PanelLanguage, key: String, n: Long) = value(language, "unit.$key", mapOf("n" to n.toString()))

    private fun countedUnit(language: PanelLanguage, key: String, n: Long) = unit(language, if (n == 1L) "$key.one" else "$key.other", n)

    /** Date as plain text (game texts, values such as a reset date); the caller converts into the system time zone. */
    fun date(language: PanelLanguage, time: ZonedDateTime): String = formatter(language, "format.date").format(time)

    fun time(language: PanelLanguage, time: ZonedDateTime): String = formatter(language, "format.time").format(time)

    fun dateTime(language: PanelLanguage, time: ZonedDateTime): String = formatter(language, "format.date-time").format(time)

    /** A decimal number with the separator of [language], e.g. `85.0` / `85,0`. */
    fun decimal(language: PanelLanguage, value: Double, digits: Int = 1): String =
        String.format(language.locale, "%.${digits}f", value)

    private val formatters = ConcurrentHashMap<Pair<PanelLanguage, String>, DateTimeFormatter>()

    private fun formatter(language: PanelLanguage, key: String): DateTimeFormatter = formatters.getOrPut(language to key) {
        DateTimeFormatter.ofPattern(find(language, key) ?: error("$key missing in $BASE.properties"), language.locale)
    }
}
