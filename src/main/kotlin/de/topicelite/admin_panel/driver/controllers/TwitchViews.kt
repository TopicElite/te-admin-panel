package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.twitch.enums.TwitchCreatorTier
import de.topicelite.admin_panel.twitch.enums.TwitchStreamStatus
import de.topicelite.admin_panel.twitch.services.StreamerExtensions
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

/** Channel, category or role in a select of a configuration page (Twitch, tickets). */
data class DiscordSelectOption(val id: Long, val label: String)

/** Row of the overview table and of the 15 s refresh (`/twitch/api/status`). */
data class StreamerRow(
    val id: Long,
    val loginName: String,
    val displayName: String,
    val profileImageUrl: String,
    val enabled: Boolean,
    val note: String,
    val tierLabel: String?,
    val tierColor: String?,
    val discordName: String?,
    val discordId: String?,
    val status: TwitchStreamStatus,
    val statusLabel: String,
    val currentTitle: String,
    val currentGame: String,
    val viewerCount: Int,
)

/** Header and key figures of the streamer page. */
data class StreamerDetail(
    val id: Long,
    val loginName: String,
    val displayName: String,
    val profileImageUrl: String,
    val enabled: Boolean,
    val note: String,
    val tier: TwitchCreatorTier?,
    val discordName: String?,
    val discordId: String?,
    val createdAt: LocalDateTime,
    val twitchCreatedAt: LocalDateTime?,
    val status: TwitchStreamStatus,
    val statusLabel: String,
    val currentTitle: String,
    val currentGame: String,
    val viewerCount: Int,
    /** `null` = no session was ever recorded. */
    val lastLiveAt: LocalDateTime?,
    val liveNow: Boolean,
)

/** One row of the stream history. Durations are preformatted, Thymeleaf cannot format a `Duration`. */
data class SessionRow(
    /**
     * "Sa 02.08." / "Sat 08-02", built in the controller instead of `#times.format`: the weekday needs the
     * language of the panel user, `#times` formats with `Locale.ROOT`. Pattern: `twitch.format.history-date`.
     */
    val dateLabel: String,
    val startedAt: LocalDateTime,
    val endedAt: LocalDateTime?,
    val running: Boolean,
    val duration: String,
    val matchedDuration: String,
    val matched: Boolean,
    val avgViewers: Int,
    val peakViewers: Int,
    val title: String,
    val game: String,
)

/** `discordId` as string: Discord snowflakes exceed 2^53, JavaScript would round them when parsing JSON. */
data class UserOption(val id: Long, val label: String, val discordId: String)

/** Pure helpers of the Twitch pages. */
object TwitchFormat {
    private const val SECONDS_PER_MINUTE = 60
    private const val SECONDS_PER_HOUR = 3600

    /**
     * "12h 30m" / "45m". No seconds: with a polling interval of two minutes they would pretend a precision
     * the data does not have.
     */
    fun duration(seconds: Long): String {
        if (seconds < SECONDS_PER_MINUTE) return "0m"
        val hours = seconds / SECONDS_PER_HOUR
        val minutes = (seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
    }

    /**
     * Monday of the requested week (`week` = ISO date, normalised to its Monday), never after the current
     * week; without or with an unreadable value the current week.
     */
    fun weekStart(week: String?, today: LocalDate): LocalDate {
        val thisWeek = today.with(DayOfWeek.MONDAY)
        return week?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.with(DayOfWeek.MONDAY)
            ?.coerceAtMost(thisWeek)
            ?: thisWeek
    }
}

/** Rights of the Twitch pages; built by each Twitch controller, no bean. */
class TwitchRights(private val extensions: StreamerExtensions) {
    /** Whoever maintains a script module's data at the streamer ([StreamerExtensions]) has to see the streamers. */
    fun canView(webUser: WebUser) = webUser.administrator ||
        webUser.permissions.canManageTwitchConfig || webUser.permissions.canManageTwitchStreamers ||
        extensions.active().any { it.grantsView(webUser) }

    fun canManageStreamers(webUser: WebUser) =
        webUser.administrator || webUser.permissions.canManageTwitchStreamers

    fun canManageConfig(webUser: WebUser) =
        webUser.administrator || webUser.permissions.canManageTwitchConfig
}
