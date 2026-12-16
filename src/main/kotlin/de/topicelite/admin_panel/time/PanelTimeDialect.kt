package de.topicelite.admin_panel.time

import org.springframework.stereotype.Component
import org.thymeleaf.context.IExpressionContext
import org.thymeleaf.dialect.AbstractDialect
import org.thymeleaf.dialect.IExpressionObjectDialect
import org.thymeleaf.expression.IExpressionObjectFactory
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor
import java.util.Locale

/**
 * Expression object `#times` in every template: times in the **system time zone** ([SystemTime]).
 * Templates use it instead of `#temporals.format`, which would print the stored UTC value
 * (`NoFixedTimeZoneTest` forbids `#temporals`). Spring Boot adds every `IDialect` bean to the template
 * engine; tests with their own engine add it themselves.
 */
@Component
class PanelTimeDialect : AbstractDialect("panel-time"), IExpressionObjectDialect {
    override fun getExpressionObjectFactory(): IExpressionObjectFactory = Factory

    private object Factory : IExpressionObjectFactory {
        override fun getAllExpressionObjectNames(): Set<String> = setOf(NAME)
        override fun buildObject(context: IExpressionContext, expressionObjectName: String): Any? =
            if (expressionObjectName == NAME) PanelTimes(context.locale) else null

        override fun isCacheable(expressionObjectName: String): Boolean = false
    }

    companion object {
        const val NAME = "times"
    }
}

/**
 * `#times` of one template run. Points in time ([LocalDateTime] = UTC, `Instant`, `OffsetDateTime`,
 * `ZonedDateTime`) are converted into the system time zone; dates ([LocalDate]) and times of day stay as they are.
 */
class PanelTimes(private val locale: Locale) {
    /** Like `#temporals.format(value, pattern)`, but in the system time zone. `null` stays `null`. */
    fun format(value: TemporalAccessor?, pattern: String): String? =
        value?.let { SystemTime.format(it, pattern, locale) }

    /** Value for `<input type="datetime-local">`: wall clock in the system time zone, minutes. */
    fun input(value: TemporalAccessor?): String? = format(value, "yyyy-MM-dd'T'HH:mm")

    /** Value for `<input type="date">` of a point in time: its day in the system time zone. */
    fun dateInput(value: TemporalAccessor?): String? = local(value)?.toLocalDate()?.toString()
        ?: (value as? LocalDate)?.toString()

    /** Wall clock in the system time zone, for templates that compute with the value. */
    fun local(value: TemporalAccessor?): LocalDateTime? = SystemTime.utcOf(value)?.let(SystemTime::toLocal)

    /** ISO instant with `Z` (`2026-12-08T09:30:00Z`) for scripts (`data-…`), which format it themselves. */
    fun iso(value: TemporalAccessor?): String? = SystemTime.utcOf(value)?.let { DateTimeFormatter.ISO_INSTANT.format(SystemTime.toInstant(it)) }

    /** The system time zone, e.g. `Europe/Berlin`. */
    fun zone(): String = SystemTime.zone().id

    /** Every zone the setting accepts. */
    fun zoneIds(): List<String> = SystemTime.zoneIds

    /** Today in the system time zone. */
    fun today(): LocalDate = SystemTime.today()
}
