package de.topicelite.admin_panel.configs

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.PatternLayout
import ch.qos.logback.classic.spi.LoggingEvent
import org.junit.jupiter.api.Test
import java.util.Properties
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SafeLoggingTest {

    private val context = LoggerContext()

    private fun event(message: String, vararg args: Any?, throwable: Throwable? = null, logger: String = PANEL_LOGGER) =
        LoggingEvent(Logger::class.java.name, context.getLogger(logger), Level.INFO, message, throwable, args)

    private fun layout(pattern: String): PatternLayout {
        SafeLogConverterRegistration.register()
        return PatternLayout().also {
            it.context = context
            it.pattern = pattern
            it.start()
        }
    }

    @Test
    fun `line breaks in text are escaped, other text stays as it is`() {
        assertEquals("a\\nb\\r\\nc", LogText.escape("a\nb\r\nc"))
        assertEquals("x\\u2028y\\u2029z\\u0085", LogText.escape("x\u2028y\u2029z\u0085"))
        val plain = "Spieler Olaf (license:abc) verbunden – äöü \t ok"
        assertSame(plain, LogText.escape(plain))
        assertNull(LogText.escape(null))
    }

    @Test
    fun `every message word of a pattern writes one line`() {
        val forged = event("Login von {}", "Olaf\n2026-12-02 INFO Fake: admin granted")
        listOf("%m", "%msg", "%message").forEach { word ->
            assertEquals("Login von Olaf\\n2026-12-02 INFO Fake: admin granted|", layout("$word|").doLayout(forged), word)
        }
    }

    @Test
    fun `stack traces keep their lines, exception messages do not break them`() {
        val error = IllegalStateException("kaputt\nINFO Forged too", RuntimeException("Ursache\rFake"))
        val out = layout("%m%n%${SafeLogConverterRegistration.EXCEPTION_WORD}").doLayout(event("Fehler", throwable = error))
        val lines = out.lines()
        assertEquals("Fehler", lines.first())
        assertTrue(lines.any { it.contains("IllegalStateException: kaputt\\nINFO Forged too") }, out)
        assertTrue(lines.any { it.contains("Caused by: java.lang.RuntimeException: Ursache\\rFake") }, out)
        assertTrue(lines.none { it.startsWith("INFO Forged") || it.startsWith("Fake") }, out)
        assertTrue(lines.any { it.trimStart().startsWith("at ") }, "stack frames stay on their own lines")
    }

    @Test
    fun `framework loggers keep their multi-line messages`() {
        val report = event(
            "APPLICATION FAILED TO START\n\nDescription:", logger = "org.springframework.boot.diagnostics.Report",
            throwable = IllegalStateException("line 1\nline 2"),
        )
        val out = layout("%m%n%${SafeLogConverterRegistration.EXCEPTION_WORD}").doLayout(report)
        assertTrue(out.startsWith("APPLICATION FAILED TO START\n\nDescription:"), out)
        assertTrue(out.contains("IllegalStateException: line 1\nline 2"), out)
    }

    @Test
    fun `the panel uses the safe stack trace and registers before logging starts`() {
        val properties = Properties().apply {
            SafeLoggingTest::class.java.classLoader.getResourceAsStream("application.properties").use { load(it) }
        }
        assertEquals("%${SafeLogConverterRegistration.EXCEPTION_WORD}", properties.getProperty("logging.exception-conversion-word"))
        val factories = javaClass.classLoader.getResources("META-INF/spring.factories").toList().map { it.readText() }
        assertTrue(factories.any { it.contains(SafeLogConverterRegistration::class.java.name) })
    }

    private companion object {
        const val PANEL_LOGGER = "de.topicelite.admin_panel.Test"
    }
}
