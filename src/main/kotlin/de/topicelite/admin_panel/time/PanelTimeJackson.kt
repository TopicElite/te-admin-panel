package de.topicelite.admin_panel.time

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.core.JsonGenerator
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.deser.std.StdDeserializer
import tools.jackson.databind.module.SimpleModule
import tools.jackson.databind.ser.std.StdSerializer
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * `LocalDateTime` in the JSON of the panel's own pages (Spring's Jackson 3 mapper, `docs/development.md#times`):
 *
 * - **Out:** wall clock of the system time zone without offset (`2026-12-08T10:30:00`). Page scripts treat such a
 *   value like a printed time (`new Date(…)` in the browser, FullCalendar, cut to the date) and therefore show the
 *   system time zone without knowing it.
 * - **In:** a value with offset or `Z` is converted to UTC; a value without offset is wall clock of the system
 *   time zone (what a `datetime-local` field sends) and is converted to UTC as well.
 *
 * The API `/api/v1` does not rely on this: it writes ISO strings with offset itself (`ApiV1Support.iso`).
 * The `jacksonObjectMapper()` instances (Jackson 2) of the services are not affected — they store and read
 * JSON in the database and keep UTC there.
 */
@Configuration
class PanelTimeJackson {
    @Bean
    fun panelTimeModule(): SimpleModule = SimpleModule("panel-time")
        .addSerializer(LocalDateTime::class.java, SystemZoneSerializer)
        .addDeserializer(LocalDateTime::class.java, SystemZoneDeserializer)

    object SystemZoneSerializer : StdSerializer<LocalDateTime>(LocalDateTime::class.java) {
        override fun serialize(value: LocalDateTime, gen: JsonGenerator, provider: SerializationContext) {
            gen.writeString(DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(SystemTime.toLocal(value)))
        }
    }

    object SystemZoneDeserializer : StdDeserializer<LocalDateTime>(LocalDateTime::class.java) {
        override fun deserialize(p: JsonParser, ctxt: DeserializationContext): LocalDateTime? =
            parse(p.valueAsString)
    }

    companion object {
        /** UTC value of a JSON time; `null` for blank text. Throws for text that is no time. */
        fun parse(text: String?): LocalDateTime? {
            val value = text?.trim().orEmpty()
            if (value.isEmpty()) return null
            if (value.endsWith("Z") || value.endsWith("z")) return SystemTime.fromInstant(Instant.parse(value.uppercase()))
            if (OFFSET.containsMatchIn(value)) return SystemTime.utcOf(OffsetDateTime.parse(value))
            return SystemTime.toUtc(LocalDateTime.parse(value))
        }

        private val OFFSET = Regex("T.*[+-]\\d{2}:?\\d{2}$")
    }
}
