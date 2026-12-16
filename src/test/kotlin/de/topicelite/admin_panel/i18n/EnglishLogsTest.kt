package de.topicelite.admin_panel.i18n

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Log lines are always English, whatever language the panel or a team member uses: operators share logs in issues,
 * and one language keeps them searchable. The test reads every `log.…(…)`/`logger.…(…)` call in the core and the
 * script modules, takes the string literals of the call (without `${…}` and `$name`) and fails on umlauts or
 * typical German words.
 */
class EnglishLogsTest {

    @Test
    fun `no log call has a german message`() {
        val found = roots()
            .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" } }
            .flatMap { file -> germanCalls(file.readText()).map { (line, call) -> "${file.invariantPath()}:$line $call" } }

        assertEquals(emptyList(), found)
    }

    @Test
    fun `the check catches german and lets english through`() {
        listOf(
            """logger.warn("Abruf fehlgeschlagen: {}", e.message)""",
            """log.info("Discord-Bot verbindet mit Server {}", id)""",
            """logger.error("Begrüßung für userId={} kaputt", id, e)""",
            "logger.info(\n    \"Kommentar aus Thread {} nicht uebernommen\",\n    id,\n)",
            """logger.warn("Import ${'$'}{batch.id} abgebrochen")""",
        ).forEach { assertTrue(germanCalls(it).isNotEmpty(), it) }
        listOf(
            """logger.warn("Fetch failed: {}", e.message)""",
            """log.info("Discord bot connects to guild {}", id)""",
            """logger.warn("Skipped ${'$'}{task.nicht} for ${'$'}keine")""",
            """logger.info("Player {} left", name) // nicht wichtig""",
        ).forEach { assertTrue(germanCalls(it).isEmpty(), it) }
    }

    private fun File.invariantPath() = path.replace('\\', '/')

    private fun roots(): List<File> =
        (listOf("src/main/kotlin") +
            (File("script-modules").listFiles()?.filter { it.isDirectory }?.map { "${it.path}/src/main/kotlin" } ?: emptyList()))
            .map(::File).filter { it.isDirectory }

    private companion object {
        val CALL = Regex("""\b(?:log|logger|LOG|LOGGER)\.(?:info|warn|error|debug|trace)\(""")

        val GERMAN = Regex(
            "[äöüÄÖÜß]|\\b(?:nicht|wurde|wurden|konnte|konnten|fehlgeschlagen|kein|keine|keinen|ist|und|mit|von|der|das|" +
                "den|dem|des|bei|beim|nach|ohne|wird|werden|sind|oder|auf|aus|zum|zur|noch|nur|ein|eine|einen|im|zu|" +
                "Fehler|abgebrochen|gestartet|gespeichert|erfolgreich|fehlt|Anfrage|gesendet|geladen|erstellt|" +
                "aktualisiert|entfernt|Antwort|Nachricht|Kanal|Rolle|alle|neu|neue|verworfen|gefunden|Verbindung|" +
                "abgelaufen|uebernommen|geloescht|uebersprungen|verbunden|beigetreten|verlassen|beendet|registriert|" +
                "nachgetragen|Fahrzeug|angelegt|abgelehnt|geleert|fertig|geschrieben|Zeilen|Tabellen|durch|empfangen|" +
                "fuer|bereits|Wiederholung|Serverfehler|Besitzer|nachgeliefert|passiert|Verbindungsfehler|unbekannt|" +
                "Wartungsmodus|Projekt|Verbindungen|zugewiesen|Dateien|Rezepte)\\b",
        )

        /** Line number and the call (one line) for every log call whose literal text reads German. */
        fun germanCalls(text: String): List<Pair<Int, String>> =
            CALL.findAll(text).mapNotNull { match ->
                val call = callText(text, match.range.first)
                if (literals(call).any { GERMAN.containsMatchIn(it) }) {
                    text.substring(0, match.range.first).count { it == '\n' } + 1 to call.replace(Regex("\\s+"), " ")
                } else {
                    null
                }
            }.toList()

        /** From the call's start to its closing parenthesis, skipping parentheses inside strings. */
        fun callText(text: String, start: Int): String {
            var depth = 0
            var inString = false
            var i = start
            while (i < text.length) {
                val c = text[i]
                if (inString) {
                    if (c == '\\') { i += 2; continue }
                    if (c == '"') inString = false
                } else when (c) {
                    '"' -> inString = true
                    '(' -> depth++
                    ')' -> if (--depth == 0) return text.substring(start, i + 1)
                }
                i++
            }
            return text.substring(start, minOf(text.length, start + 300))
        }

        /** The string literals of a call, with `${…}` expressions and `$name` references taken out. */
        fun literals(call: String): List<String> {
            val out = mutableListOf<String>()
            var i = 0
            while (i < call.length) {
                if (call[i] != '"') { i++; continue }
                val raw = call.startsWith("\"\"\"", i)
                var j = if (raw) i + 3 else i + 1
                val text = StringBuilder()
                while (j < call.length && !(if (raw) call.startsWith("\"\"\"", j) else call[j] == '"')) {
                    when {
                        !raw && call[j] == '\\' -> { text.append(call, j, minOf(call.length, j + 2)); j += 2 }
                        call[j] == '$' && call.getOrNull(j + 1) == '{' -> {
                            var depth = 0
                            while (j < call.length) {
                                if (call[j] == '{') depth++
                                if (call[j] == '}' && --depth == 0) break
                                j++
                            }
                            j++
                            text.append(' ')
                        }
                        else -> { text.append(call[j]); j++ }
                    }
                }
                out += text.toString().replace(Regex("""\$[A-Za-z_][A-Za-z0-9_.]*"""), " ")
                i = j + if (raw) 3 else 1
            }
            return out
        }
    }
}
