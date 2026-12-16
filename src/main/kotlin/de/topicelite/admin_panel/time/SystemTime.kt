package de.topicelite.admin_panel.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor
import java.util.Locale

/**
 * Time in the panel (`docs/development.md#times`).
 *
 * - **Stored and computed in UTC.** Every `LocalDateTime` of the panel — entity fields, values from
 *   services, model attributes — is a UTC wall clock. New values come from [utcNow]. The JVM runs in UTC
 *   (`AdminPanelApplication`), Hibernate writes with `hibernate.jdbc.time_zone=UTC`.
 * - **Shown in the system time zone** (`general.time-zone`, Settings → Appearance, chosen in `/setup`):
 *   templates through `#times` ([PanelTimes]), Kotlin through [format]/[toLocal], Discord through
 *   `<t:…>` ([DiscordTimestamps]).
 * - **Day boundaries** ("today", "this week", a day in a chart) are days of the system time zone:
 *   [today], [dateOf], [startOfDayUtc].
 * - **Game databases** have their own time zone per server; [fromZone]/[toZone] convert at the border.
 *
 * The zone is kept here (not in a bean) so that entities and plain helpers can use it; [SystemTimeZoneSync]
 * keeps it equal to the setting.
 */
object SystemTime {
    val UTC: ZoneOffset = ZoneOffset.UTC

    @Volatile
    private var current: ZoneId = UTC

    /** The system time zone (`general.time-zone`). */
    fun zone(): ZoneId = current

    /** Set by [SystemTimeZoneSync]; tests may set it and must reset it to [UTC]. */
    fun use(zone: ZoneId) {
        current = zone
    }

    /** Current UTC wall clock: the value to store. */
    fun nowUtc(): LocalDateTime = LocalDateTime.now(UTC)

    /** Current wall clock in the system time zone — for day logic and display only, never to store. */
    fun nowLocal(): LocalDateTime = LocalDateTime.now(current)

    /** Today in the system time zone. */
    fun today(): LocalDate = LocalDate.now(current)

    /** A stored UTC value as wall clock in the system time zone. */
    fun toLocal(utc: LocalDateTime): LocalDateTime = utc.atOffset(UTC).atZoneSameInstant(current).toLocalDateTime()

    /** A wall clock entered in the system time zone (form input, day boundary) as UTC value to store or compare. */
    fun toUtc(local: LocalDateTime): LocalDateTime = local.atZone(current).withZoneSameInstant(UTC).toLocalDateTime()

    /** The day of a stored UTC value in the system time zone. */
    fun dateOf(utc: LocalDateTime): LocalDate = toLocal(utc).toLocalDate()

    /** Start of [date] in the system time zone, as UTC value (for `>=` comparisons with stored values). */
    fun startOfDayUtc(date: LocalDate): LocalDateTime =
        date.atStartOfDay(current).withZoneSameInstant(UTC).toLocalDateTime()

    fun toInstant(utc: LocalDateTime): Instant = utc.toInstant(UTC)

    fun fromInstant(instant: Instant): LocalDateTime = LocalDateTime.ofInstant(instant, UTC)

    /** Any point in time as UTC wall clock; `null` for values without a point in time (a date). */
    fun utcOf(value: Any?): LocalDateTime? = when (value) {
        null -> null
        is LocalDateTime -> value
        is Instant -> fromInstant(value)
        is OffsetDateTime -> value.withOffsetSameInstant(UTC).toLocalDateTime()
        is ZonedDateTime -> value.withZoneSameInstant(UTC).toLocalDateTime()
        else -> null
    }

    /** A wall clock of a game database with time zone [zone] as UTC value. */
    fun fromZone(value: LocalDateTime, zone: ZoneId): LocalDateTime =
        value.atZone(zone).withZoneSameInstant(UTC).toLocalDateTime()

    /** A UTC value as wall clock of a game database with time zone [zone]. */
    fun toZone(utc: LocalDateTime, zone: ZoneId): LocalDateTime =
        utc.atOffset(UTC).atZoneSameInstant(zone).toLocalDateTime()

    /**
     * Formats a point in time ([LocalDateTime] = UTC, [Instant], [OffsetDateTime], [ZonedDateTime]) in the
     * system time zone; dates and times without a point in time ([LocalDate], `LocalTime`) as they are.
     */
    fun format(value: TemporalAccessor?, pattern: String, locale: Locale = Locale.ROOT): String {
        if (value == null) return ""
        val formatter = DateTimeFormatter.ofPattern(pattern, locale)
        return utcOf(value)?.let { formatter.format(toLocal(it)) } ?: formatter.format(value)
    }

    /** `dd.MM.yyyy HH:mm` for logs, audit texts and other places without a language. */
    fun display(value: TemporalAccessor?): String = format(value, DISPLAY_PATTERN)

    /** All zone IDs the setting accepts, sorted. */
    val zoneIds: List<String> by lazy { ZoneId.getAvailableZoneIds().filter { '/' in it || it == "UTC" }.sorted() }

    const val DISPLAY_PATTERN = "dd.MM.yyyy HH:mm"
}

/** Current UTC wall clock; the value every timestamp of the panel stores. */
fun utcNow(): LocalDateTime = SystemTime.nowUtc()
