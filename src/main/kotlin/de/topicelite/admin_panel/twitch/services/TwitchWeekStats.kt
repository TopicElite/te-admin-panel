package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.twitch.entities.TwitchStreamSession
import java.time.Duration

/**
 * Stats of a period, each twice: total and with a matching title (time the title matched the whitelist).
 *
 * With the whitelist off, `TwitchNotifyConfigService.titleMatches()` is always `true`, so both columns
 * are identical. The detail page points this out.
 */
data class TwitchWeekStats(
    val totalCount: Int,
    val matchedCount: Int,
    val totalSeconds: Long,
    val matchedSeconds: Long,
    val totalAvgViewers: Int,
    val matchedAvgViewers: Int,
    val totalPeakViewers: Int,
    val matchedPeakViewers: Int,
) {
    val empty: Boolean get() = totalCount == 0

    companion object {
        val EMPTY = TwitchWeekStats(0, 0, 0, 0, 0, 0, 0, 0)

        /**
         * Computed in memory rather than as a JPQL aggregate: a week has a handful of sessions, and the
         * detail page needs the same list for the history anyway.
         *
         * - Total duration comes from `startedAt`/`endedAt` (exact Helix timestamps), not summed gaps.
         * - Matched duration must come from `matchedSeconds`, since the title can change mid-stream.
         * - Average viewers = sum of samples / sample count. Samples follow the fixed interval, so this
         *   is time-weighted rather than skewed per session.
         */
        fun aggregate(sessions: List<TwitchStreamSession>): TwitchWeekStats {
            if (sessions.isEmpty()) return EMPTY

            val matchedSessions = sessions.filter { it.matched }
            val viewerSamples = sessions.sumOf { it.viewerSamples }
            val matchedSamples = sessions.sumOf { it.matchedViewerSamples }

            return TwitchWeekStats(
                totalCount = sessions.size,
                matchedCount = matchedSessions.size,
                totalSeconds = sessions.sumOf {
                    Duration.between(it.startedAt, it.effectiveEnd).seconds.coerceAtLeast(0)
                },
                matchedSeconds = sessions.sumOf { it.matchedSeconds },
                // No samples, no division: a stream that started and ended between two ticks has a
                // duration but no viewer value.
                totalAvgViewers = if (viewerSamples > 0) (sessions.sumOf { it.viewerSum } / viewerSamples).toInt() else 0,
                matchedAvgViewers = if (matchedSamples > 0) (sessions.sumOf { it.matchedViewerSum } / matchedSamples).toInt() else 0,
                totalPeakViewers = sessions.maxOf { it.peakViewers },
                matchedPeakViewers = matchedSessions.maxOfOrNull { it.matchedPeakViewers } ?: 0,
            )
        }
    }
}
