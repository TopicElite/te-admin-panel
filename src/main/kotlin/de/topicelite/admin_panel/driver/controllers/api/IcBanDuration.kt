package de.topicelite.admin_panel.driver.controllers.api

import java.time.LocalDateTime

/**
 * Duration of a ban from the in-game staff menu (minutes, empty = permanent).
 */
sealed interface IcBanDuration {
    data object Permanent : IcBanDuration
    data class Temporary(val minutes: Int) : IcBanDuration {
        fun endTime(now: LocalDateTime): LocalDateTime = now.plusMinutes(minutes.toLong())
    }
    data class Invalid(val message: String) : IcBanDuration

    companion object {
        /** Ten years: anything longer is a typo for a permanent ban. */
        const val MAX_MINUTES = 10 * 366 * 24 * 60

        fun parse(minutes: Int?): IcBanDuration = when {
            minutes == null -> Permanent
            minutes < 1 -> Invalid("The duration must be at least 1 minute.")
            minutes > MAX_MINUTES -> Invalid("The duration is too long. Without a duration the ban is permanent.")
            else -> Temporary(minutes)
        }
    }
}
