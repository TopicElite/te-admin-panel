package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.twitch.entities.TwitchStreamSession
import java.time.Duration

/**
 * Kennzahlen eines Zeitraums, jeweils doppelt: **gesamt** und **mit unserem Titel** (also nur die
 * Zeit, in der der Streamtitel zur Whitelist passte).
 *
 * ⚠️ Ist die Titel-Whitelist abgeschaltet, liefert `TwitchNotifyConfigService.titleMatches()` immer
 * `true` — beide Spalten sind dann zwangsläufig identisch. Die Detailseite weist darauf hin,
 * sonst liest man die Gleichheit als Zufall.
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
         * Reine Rechenfunktion ohne DB — deshalb hier statt als JPQL-Aggregat: eine Woche hat eine
         * Handvoll Sessions, und die Detailseite braucht dieselbe Liste ohnehin für die Historie.
         *
         * - **Dauer gesamt** kommt aus `startedAt`/`endedAt` (Helix-Zeitstempel, exakt), nicht aus
         *   den aufaddierten Messabständen.
         * - **Dauer mit unserem Titel** muss dagegen aus `matchedSeconds` kommen: der Titel kann
         *   mitten im Stream wechseln.
         * - **Ø Zuschauer** = Summe aller Messwerte / Anzahl Messungen. Die Messungen liegen im
         *   festen Scheduler-Takt, damit ist das zeitgewichtet und nicht nach Session verzerrt.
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
                // Ohne Messung keine Division — ein Stream, der zwischen zwei Ticks anfing und
                // endete, hat eine Dauer, aber keinen einzigen Zuschauerwert.
                totalAvgViewers = if (viewerSamples > 0) (sessions.sumOf { it.viewerSum } / viewerSamples).toInt() else 0,
                matchedAvgViewers = if (matchedSamples > 0) (sessions.sumOf { it.matchedViewerSum } / matchedSamples).toInt() else 0,
                totalPeakViewers = sessions.maxOf { it.peakViewers },
                matchedPeakViewers = matchedSessions.maxOfOrNull { it.matchedPeakViewers } ?: 0,
            )
        }
    }
}
