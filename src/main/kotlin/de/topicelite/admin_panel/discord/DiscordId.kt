package de.topicelite.admin_panel.discord

import de.topicelite.admin_panel.entities.User
import net.dv8tion.jda.api.entities.UserSnowflake
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * The Discord id of an account (a user or a bot), the snowflake Discord hands out: `123456789012345678`.
 *
 * A type of its own so that it cannot be mixed up with the other numbers that travel next to it: the panel user
 * id (`users.id`), the team member id (`web_user.id`), a connection id or a time stamp — all of them `Long` too.
 * Role, channel and guild ids are snowflakes as well, but they are not accounts and do not get this type.
 *
 * Starts where an id enters the panel: [orNull] for a number (a JDA `idLong`, a stored row), [parse] for text (a
 * request parameter, a bridge field), [User.discordId] for a stored user. Entity columns, JSON, templates, the
 * session and SQL parameters keep the plain number ([value]); a value class getter would carry a renamed JVM name
 * that Thymeleaf, Jackson and Hibernate do not see, and a nullable `DiscordId?` is boxed, so a serialised form
 * would change. JDA calls get [value] as well.
 */
@JvmInline
value class DiscordId(val value: Long) {
    init {
        require(isValid(value)) { "Not a Discord id: $value" }
    }

    /** When the account was created, in UTC: the upper bits of every snowflake carry the time. */
    val createdAt: LocalDateTime
        get() = LocalDateTime.ofInstant(Instant.ofEpochMilli((value shr TIMESTAMP_SHIFT) + DISCORD_EPOCH_MS), ZoneOffset.UTC)

    override fun toString(): String = value.toString()

    companion object {
        /** 2015-01-01T00:00:00Z, the zero point of Discord ids. */
        private const val DISCORD_EPOCH_MS = 1_420_070_400_000L
        private const val TIMESTAMP_SHIFT = 22
        private val DIGITS = Regex("[0-9]{1,19}")

        /** Discord ids are positive; `0` is what the panel stores for "nobody". */
        fun isValid(value: Long?): Boolean = value != null && value > 0

        /** `null` for `null`, `0` and negative numbers. */
        fun orNull(value: Long?): DiscordId? = value?.takeIf(::isValid)?.let(::DiscordId)

        /** An id as text, trimmed and only digits (no sign, no `discord:` prefix); `null` for anything else. */
        fun parse(raw: String?): DiscordId? =
            raw?.trim()?.takeIf(DIGITS::matches)?.toLongOrNull()?.let(::orNull)
    }
}

/**
 * The Discord id of a stored user. Every write path creates users from a real account id (connect, Discord
 * events, import), so the column never holds `0` for a saved user.
 */
val User.discordId: DiscordId get() = DiscordId(discordIdLong)

/** The id of an account as JDA hands it over (`User`, `Member`); Discord ids are always positive. */
val UserSnowflake.discordId: DiscordId get() = DiscordId(idLong)
