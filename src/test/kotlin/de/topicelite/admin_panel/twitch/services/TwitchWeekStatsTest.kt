package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.twitch.entities.TwitchStreamSession
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `aggregate` ist die einzige Rechenstelle hinter den Wochenkacheln der Streamer-Detailseite.
 * Die Zahlen sind nicht nachpruefbar: Twitch gibt vergangene Zuschauerzahlen nicht heraus, es gibt
 * also keine zweite Quelle, gegen die ein falscher Wert auffallen wuerde. Deshalb sind hier vor
 * allem die Faelle festgehalten, in denen sich still eine Null oder eine Division einschleicht.
 */
class TwitchWeekStatsTest {

    private val base: LocalDateTime = LocalDateTime.of(2026, 8, 3, 20, 0)

    private fun session(
        startOffsetHours: Long = 0,
        durationMinutes: Long = 120,
        running: Boolean = false,
        matched: Boolean = false,
        matchedSeconds: Long = 0,
        viewerSum: Long = 0,
        viewerSamples: Int = 0,
        peak: Int = 0,
        matchedViewerSum: Long = 0,
        matchedViewerSamples: Int = 0,
        matchedPeak: Int = 0,
    ): TwitchStreamSession {
        val start = base.plusHours(startOffsetHours)
        val end = start.plusMinutes(durationMinutes)
        return TwitchStreamSession(
            startedAt = start,
            endedAt = if (running) null else end,
            lastSeenAt = end,
            matchedSeconds = matchedSeconds,
            matched = matched,
            peakViewers = peak,
            viewerSum = viewerSum,
            viewerSamples = viewerSamples,
            matchedPeakViewers = matchedPeak,
            matchedViewerSum = matchedViewerSum,
            matchedViewerSamples = matchedViewerSamples,
        )
    }

    @Test
    fun `leere Woche liefert lauter Nullen statt einer Division durch null`() {
        val stats = TwitchWeekStats.aggregate(emptyList())
        assertEquals(0, stats.totalCount)
        assertEquals(0, stats.totalAvgViewers)
        assertEquals(0, stats.totalPeakViewers)
        assertEquals(0L, stats.totalSeconds)
    }

    @Test
    fun `Dauer kommt aus den Helix-Zeitstempeln, nicht aus den Messabstaenden`() {
        // matchedSeconds ist bewusst kleiner als die Laufzeit: der Titel passte nur zeitweise.
        val stats = TwitchWeekStats.aggregate(
            listOf(session(durationMinutes = 120, matched = true, matchedSeconds = 1800)),
        )
        assertEquals(7200L, stats.totalSeconds)
        assertEquals(1800L, stats.matchedSeconds)
    }

    @Test
    fun `laufende Session zaehlt bis zur letzten Sichtung`() {
        // endedAt ist null - ohne den Rueckgriff auf lastSeenAt waere die Dauer 0 oder negativ.
        val stats = TwitchWeekStats.aggregate(listOf(session(durationMinutes = 45, running = true)))
        assertEquals(2700L, stats.totalSeconds)
    }

    @Test
    fun `Durchschnitt wiegt Messungen, nicht Sessions`() {
        // Ein langer Stream mit 6 Messungen a 100 und ein kurzer mit 2 Messungen a 20:
        // (600 + 40) / 8 = 80 - nicht der Mittelwert der beiden Session-Schnitte, der waere 60.
        val stats = TwitchWeekStats.aggregate(
            listOf(
                session(viewerSum = 600, viewerSamples = 6, peak = 140),
                session(startOffsetHours = 24, viewerSum = 40, viewerSamples = 2, peak = 25),
            ),
        )
        assertEquals(80, stats.totalAvgViewers)
        assertEquals(140, stats.totalPeakViewers)
    }

    @Test
    fun `nur passende Sessions zaehlen in die Titel-Spalte`() {
        val stats = TwitchWeekStats.aggregate(
            listOf(
                session(
                    matched = true, matchedSeconds = 3600,
                    viewerSum = 300, viewerSamples = 3, peak = 150,
                    matchedViewerSum = 300, matchedViewerSamples = 3, matchedPeak = 150,
                ),
                // Fremder Stream: taucht in "gesamt" auf, darf die Titel-Spalte nicht anfassen.
                session(startOffsetHours = 24, viewerSum = 900, viewerSamples = 3, peak = 400),
            ),
        )
        assertEquals(2, stats.totalCount)
        assertEquals(1, stats.matchedCount)
        assertEquals(200, stats.totalAvgViewers)
        assertEquals(100, stats.matchedAvgViewers)
        assertEquals(400, stats.totalPeakViewers)
        assertEquals(150, stats.matchedPeakViewers)
    }

    @Test
    fun `Session ohne jede Messung hat eine Dauer, aber keinen Zuschauerschnitt`() {
        // Faengt zwischen zwei Ticks an und endet wieder - viewerSamples bleibt 0.
        val stats = TwitchWeekStats.aggregate(listOf(session(durationMinutes = 1)))
        assertEquals(60L, stats.totalSeconds)
        assertEquals(0, stats.totalAvgViewers)
        assertEquals(1, stats.totalCount)
    }
}
