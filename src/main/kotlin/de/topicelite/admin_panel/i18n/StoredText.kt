package de.topicelite.admin_panel.i18n

/**
 * Texts the panel stores in the database (audit values, import notes, transfer logs) and shows later to
 * readers of any language. Instead of a finished sentence the database holds tokens `⟦key|arg|arg⟧`, which
 * [PanelMessages.stored] turns into the reader's language. A token may stand alone or inside a longer text
 * ("⟦deploy.log.backup-none⟧ /path"), and a text may hold several.
 *
 * Rows from before the tokens hold German sentences. [LEGACY] maps the known ones to their key, so they
 * show in the reader's language too; anything else stays as it was written.
 */
object StoredText {
    private const val OPEN = '⟦'
    private const val CLOSE = '⟧'
    private const val SEPARATOR = '|'

    private val TOKEN = Regex("⟦([a-z0-9][a-z0-9.-]*)((?:\\|[^⟧]*)?)⟧")

    /** One token. Arguments are plain texts; the separator and the closing bracket inside them are replaced. */
    fun of(key: String, vararg args: Any?): String = buildString {
        append(OPEN).append(key)
        args.forEach { append(SEPARATOR).append(clean(it?.toString().orEmpty())) }
        append(CLOSE)
    }

    /** [message] as a token; `null` when an argument is a message itself (tokens hold plain texts only). */
    fun of(message: UiMessage): String? =
        if (message.args.any { it is org.springframework.context.MessageSourceResolvable || it is Collection<*> }) null
        else of(message.key, *message.args.toTypedArray())

    /** Token for an on/off value, as modules, flags and template switches log them. */
    fun onOff(on: Boolean): String = of(if (on) "stored.on" else "stored.off")

    /** Token for a yes/no value. */
    fun yesNo(yes: Boolean): String = of(if (yes) "stored.yes" else "stored.no")

    /** true when [text] holds at least one token or is a known German text from before the tokens. */
    fun isTranslatable(text: String?): Boolean = text != null && (TOKEN.containsMatchIn(text) || legacy(text) != null)

    /**
     * [text] with every token (and a known German text from before) resolved by [translate]; `null` stays
     * `null`, any other text stays as it is.
     */
    fun resolve(text: String?, translate: (UiMessage) -> String): String? {
        if (text == null) return null
        legacy(text)?.let { return translate(it) }
        legacyStart(text)?.let { (message, rest) -> return translate(message) + rest }
        // Older "Label: value" lines only in texts without tokens: a new value may start a line with such a word
        if (!TOKEN.containsMatchIn(text)) {
            return text.split('\n').joinToString("\n") { line -> legacyLine(line)?.let { (label, rest) -> translate(label) + rest } ?: line }
        }
        return text.split('\n').joinToString("\n") { line ->
            TOKEN.replace(line) { match ->
                val args = match.groupValues[2].takeIf { it.isNotEmpty() }?.substring(1)?.split(SEPARATOR).orEmpty()
                // An unknown key (a module that is gone) shows the token as written
                translate(UiMessage(match.groupValues[1], *args.toTypedArray(), fallback = match.value))
            }
        }
    }

    private fun clean(argument: String): String = argument.replace(SEPARATOR, '¦').replace(CLOSE, ']')

    /** Whole values from before the tokens (exact text). */
    private fun legacy(text: String): UiMessage? {
        LEGACY[text]?.let { return UiMessage(it) }
        LEGACY_PATTERNS.forEach { (pattern, key) ->
            pattern.matchEntire(text)?.let { match -> return UiMessage(key, *match.groupValues.drop(1).toTypedArray()) }
        }
        return null
    }

    /** Older German sentences followed by free text (a comment, a reason): the sentence is translated, the rest kept. */
    private fun legacyStart(text: String): Pair<UiMessage, String>? {
        LEGACY_STARTS.forEach { (pattern, key) ->
            pattern.matchEntire(text)?.let { match ->
                val groups = match.groupValues.drop(1)
                return UiMessage(key, *groups.dropLast(1).toTypedArray()) to groups.last()
            }
        }
        return null
    }

    /** "Label: value" lines from before the tokens (template changes, Plane mappings). */
    private fun legacyLine(line: String): Pair<UiMessage, String>? {
        val label = line.substringBefore(':', "")
        val key = LEGACY_LABELS[label] ?: return null
        return UiMessage(key) to line.substring(label.length)
    }

    private val LEGACY = mapOf(
        "an" to "stored.on",
        "aus" to "stored.off",
        "ja" to "stored.yes",
        "nein" to "stored.no",
        "(gesetzt)" to "stored.secret.set",
        "geändert" to "stored.secret.changed",
        "verknüpft" to "stored.linked",
        "Einrichtungs-Code erzeugt" to "stored.setup.code-created",
        "Wiederherstellung angefordert, Code erzeugt" to "stored.recovery.code-created",
        "Einrichtung (Code)" to "stored.setup.actor",
        "Wiederherstellung (Code)" to "stored.recovery.actor",
        "Discord-Zugang gespeichert" to "stored.setup.discord-saved",
        "alle entlassen" to "faction.history.dismissed-all",
        "Haupt-Config, mit der txAdmin den Server startet" to "txadmin.config.server-cfg-description",
        "Schreiben fehlgeschlagen" to "txadmin.config.note.write-failed",
        "wird gesendet" to "txadmin.log.sending",
    )

    /** Patterns whose last group is the free text after the sentence; it stays as written. */
    private val LEGACY_STARTS = listOf(
        // txAdmin configs: the date of the old version is in the history next to it, the token leaves it out
        Regex("Zurück auf Stand #(\\d+) vom [0-9.]+ [0-9:]+(.*)", RegexOption.DOT_MATCHES_ALL) to "txadmin.config.note.rollback",
        Regex("Übernommen von (.+?)((?: — .*)?)", RegexOption.DOT_MATCHES_ALL) to "txadmin.config.note.copied",
        Regex("\\+(\\d+) / −(\\d+) Zeilen(.*)", RegexOption.DOT_MATCHES_ALL) to "txadmin.config.note.lines",
    )

    private val LEGACY_PATTERNS = listOf(
        Regex("Code eingelöst \\(IP (.*)\\)") to "stored.setup.code-redeemed",
        Regex("(\\d+) Anpassungen") to "stored.schema.overrides",
        Regex("Umgebung \\((PANEL_SETTING_[A-Z0-9_]+)\\)") to "stored.setting.env-actor",
        Regex("alle entlassen \\((\\d+) fehlgeschlagen\\)") to "faction.history.dismissed-all-failed",
        Regex("Probe-Login von Owner (\\d+), abgeschlossen") to "stored.setup.probe-completed",
        Regex("Probe-Login von (\\d+) abgewiesen \\(nicht in (.+)\\)") to "stored.setup.probe-refused",
        Regex("Discord-ID (\\d+) bis zum Neustart als Owner übernommen, abgeschlossen") to "stored.setup.adopted",
        Regex("Erste Anmeldung von Owner (\\d+) in einer anderen Sitzung, abgeschlossen") to "stored.setup.other-session",
    )

    private val LEGACY_LABELS = mapOf(
        "Kopfzeile" to "stored.template.author",
        "Titel" to "stored.template.title",
        "Text" to "stored.template.text",
        "Farbe" to "stored.template.color",
        "Vorschaubild" to "stored.template.thumbnail",
        "Bild" to "stored.template.image",
        "Fußzeile" to "stored.template.footer",
        "Zeitstempel" to "stored.template.timestamp",
        "Projekte" to "stored.plane.projects",
    )
}
