package de.topicelite.admin_panel.configs

import ch.qos.logback.classic.PatternLayout
import ch.qos.logback.classic.pattern.MessageConverter
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.IThrowableProxy
import org.springframework.boot.context.event.ApplicationStartingEvent
import org.springframework.boot.logging.logback.ExtendedWhitespaceThrowableProxyConverter
import org.springframework.context.ApplicationListener
import java.util.function.Supplier

/**
 * Log lines cannot be forged: names, reasons, addresses and other values from players, Discord, requests
 * or the game server end up in log messages, and a line break in one of them would start a new, fake log
 * line (CWE-117). Instead of cleaning every call, the log output does it, for every pattern layout:
 *
 * - `%m`, `%msg`, `%message` are replaced in logback's default converters by [SafeMessageConverter].
 *   Spring Boot's own patterns and any `logging.pattern.*` use them.
 * - Exceptions: `logging.exception-conversion-word=%safeWEx` (`application.properties`) puts
 *   [SafeThrowableProxyConverter] where Spring Boot's patterns write the stack trace.
 *
 * Spring Boot's logging setup (patterns, `logging.file.name`, structured logging, thresholds) stays as it
 * is; [SafeLogConverterRegistration] only has to run before it, which `META-INF/spring.factories` ensures.
 * Line breaks become the visible text `\n`, `\r` (and `\u0085`, `\u2028`, `\u2029`, which some viewers
 * treat as line breaks). A stack trace keeps its lines; only the messages of the exception and its causes
 * are escaped. Structured logging (`logging.structured.format.*`) writes JSON, which escapes on its own.
 *
 * Only the panel's own loggers (`de.topicelite.…`) are escaped: that is where values from outside are
 * logged. Spring, Tomcat, Hibernate and Liquibase keep their multi-line messages (start-up failure reports,
 * validation errors), which would otherwise become unreadable.
 */
object LogText {

    /** Logger prefix of the panel's own classes, the ones whose output is escaped. */
    const val PANEL_LOGGERS = "de.topicelite."

    fun fromPanel(event: ILoggingEvent): Boolean = event.loggerName?.startsWith(PANEL_LOGGERS) == true

    /** [text] with every line break escaped; the same instance if there is none. */
    fun escape(text: String?): String? {
        if (text == null || text.none(::isLineBreak)) return text
        val out = StringBuilder(text.length + 8)
        for (c in text) {
            when (c) {
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\u0085' -> out.append("\\u0085")
                '\u2028' -> out.append("\\u2028")
                '\u2029' -> out.append("\\u2029")
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    private fun isLineBreak(c: Char) = c == '\n' || c == '\r' || c == '\u0085' || c == '\u2028' || c == '\u2029'
}

/** `%m`, `%msg`, `%message`: the formatted message, line breaks escaped. */
class SafeMessageConverter : MessageConverter() {
    override fun convert(event: ILoggingEvent): String {
        val message = super.convert(event)
        return if (LogText.fromPanel(event)) LogText.escape(message).orEmpty() else message
    }
}

/** `%safeWEx`: Spring Boot's stack trace (`%wEx`), with the messages of the exception and its causes escaped. */
class SafeThrowableProxyConverter : ExtendedWhitespaceThrowableProxyConverter() {
    override fun convert(event: ILoggingEvent): String =
        super.convert(if (LogText.fromPanel(event) && event.throwableProxy != null) SafeExceptionEvent(event) else event)
}

/** The event with its exception seen through [SafeThrowableProxy]. */
private class SafeExceptionEvent(private val delegate: ILoggingEvent) : ILoggingEvent by delegate {
    override fun getThrowableProxy(): IThrowableProxy? = delegate.throwableProxy?.let(::SafeThrowableProxy)
}

/** An exception as logback sees it, with escaped messages all the way down. */
private class SafeThrowableProxy(private val delegate: IThrowableProxy) : IThrowableProxy by delegate {
    override fun getMessage(): String? = LogText.escape(delegate.message)
    override fun getCause(): IThrowableProxy? = delegate.cause?.let(::SafeThrowableProxy)
    override fun getSuppressed(): Array<IThrowableProxy>? =
        delegate.suppressed?.map { SafeThrowableProxy(it) as IThrowableProxy }?.toTypedArray()
}

/**
 * Puts the converters into logback's default converter table on [ApplicationStartingEvent], before Spring
 * Boot builds its appenders (that happens on the environment-prepared event). Registered in
 * `META-INF/spring.factories`, so it also runs for `@SpringBootTest`. Idempotent.
 */
class SafeLogConverterRegistration : ApplicationListener<ApplicationStartingEvent> {

    override fun onApplicationEvent(event: ApplicationStartingEvent) = register()

    companion object {
        /** Conversion word for the stack trace, set as `logging.exception-conversion-word=%safeWEx`. */
        const val EXCEPTION_WORD = "safeWEx"

        fun register() {
            @Suppress("UNCHECKED_CAST")
            val defaults = PatternLayout.DEFAULT_CONVERTER_SUPPLIER_MAP as MutableMap<String, Supplier<*>>
            listOf("m", "msg", "message").forEach { defaults[it] = Supplier { SafeMessageConverter() } }
            defaults[EXCEPTION_WORD] = Supplier { SafeThrowableProxyConverter() }
        }
    }
}
