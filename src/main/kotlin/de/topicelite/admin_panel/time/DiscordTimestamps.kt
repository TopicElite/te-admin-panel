package de.topicelite.admin_panel.time

import java.time.Instant
import java.time.LocalDateTime

/**
 * Times in Discord messages as `<t:…>`: Discord shows each reader their own local time, so a message needs
 * no time zone at all (`docs/development.md#times`). [LocalDateTime] values are UTC like everywhere in the panel.
 */
object DiscordTimestamps {
    /** Date and time, e.g. "8 December 2026 09:30". */
    fun full(at: Instant): String = "<t:${at.epochSecond}:f>"
    fun full(utc: LocalDateTime): String = full(SystemTime.toInstant(utc))

    /** Date only. */
    fun date(at: Instant): String = "<t:${at.epochSecond}:D>"
    fun date(utc: LocalDateTime): String = date(SystemTime.toInstant(utc))

    /** Time only. */
    fun time(at: Instant): String = "<t:${at.epochSecond}:t>"
    fun time(utc: LocalDateTime): String = time(SystemTime.toInstant(utc))

    /** Relative ("in 3 hours"). */
    fun relative(at: Instant): String = "<t:${at.epochSecond}:R>"
    fun relative(utc: LocalDateTime): String = relative(SystemTime.toInstant(utc))
}
