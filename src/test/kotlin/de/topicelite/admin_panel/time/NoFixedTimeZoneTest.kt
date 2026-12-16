package de.topicelite.admin_panel.time

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The panel stores UTC and shows the system time zone from the settings (`docs/development.md#times`). No code may
 * fix a zone of its own (`Europe/Berlin`), ask the JVM or the browser for theirs, print a stored value with
 * `#temporals` (UTC) or give `@Scheduled` a `zone` (cron jobs run in the system time zone through
 * [SystemZoneTaskScheduler]).
 */
class NoFixedTimeZoneTest {

    @Test
    fun `no code fixes or guesses a time zone`() {
        val found = roots()
            .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension in EXTENSIONS && f.invariantPath() !in ALLOWED } }
            .flatMap { file -> file.readLines().mapIndexed { index, line -> Triple(file.invariantPath(), index + 1, line) } }
            .filterNot { (_, _, text) -> text.trimStart().let { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") } }
            .flatMap { (path, line, text) -> FORBIDDEN.filter { it.containsMatchIn(text) }.map { "$path:$line ${text.trim()}" } }

        assertEquals(emptyList(), found)
    }

    @Test
    fun `the patterns catch the old forms`() {
        listOf(
            """val now = LocalDateTime.now(ZoneId.of("Europe/Berlin"))""",
            """@Scheduled(cron = "0 0 4 * * *", zone = "Europe/Berlin")""",
            """var createdAt: LocalDateTime = LocalDateTime.now(),""",
            """val today = LocalDate.now()""",
            """ZoneId.systemDefault()""",
            """<td th:text="${'$'}{#temporals.format(x.createdAt, 'dd.MM.yyyy')}">""",
            """new Date(ts).toLocaleTimeString('de-DE', { timeZone: 'Europe/Berlin' })""",
            """LocalDateTime.now(BERLIN)""",
        ).forEach { sample -> assertTrue(FORBIDDEN.any { it.containsMatchIn(sample) }, sample) }
        listOf(
            """var createdAt: LocalDateTime = utcNow(),""",
            """val today = SystemTime.today()""",
            """LocalDateTime.now(clock)""",
            """<td th:text="${'$'}{#times.format(x.createdAt, 'dd.MM.yyyy')}">""",
            """TEI18n.dateTime(e.ts, { hour: '2-digit' })""",
        ).forEach { sample -> assertTrue(FORBIDDEN.none { it.containsMatchIn(sample) }, sample) }
    }

    private fun File.invariantPath() = path.replace('\\', '/')

    private fun roots(): List<File> =
        (listOf("src/main/kotlin", "src/main/resources/templates", "src/main/resources/static/js") +
            (File("script-modules").listFiles()?.filter { it.isDirectory }?.flatMap { m ->
                listOf("src/main/kotlin", "src/main/resources/templates", "src/main/resources/static/js").map { "${m.path}/$it" }
            } ?: emptyList()))
            .map(::File).filter { it.isDirectory }

    private companion object {
        val EXTENSIONS = setOf("kt", "html", "js")

        /** The only place that knows the zones. */
        val ALLOWED = setOf("src/main/kotlin/de/topicelite/admin_panel/time/SystemTime.kt")

        val FORBIDDEN = listOf(
            Regex("""Europe/"""),
            Regex("""\bBERLIN\b|nowBerlin"""),
            Regex("""ZoneId\.systemDefault\(\)|TimeZone\.getDefault\(\)"""),
            Regex("""LocalDate(Time)?\.now\(\s*\)"""),
            Regex("""@Scheduled\([^)]*\bzone\s*="""),
            Regex("""#temporals\."""),
            Regex("""timeZone:\s*['"]"""),
        )
    }
}
