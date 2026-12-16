package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.twitch.entities.TwitchStreamSession
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import de.topicelite.admin_panel.twitch.repositories.TwitchStreamSessionRepository
import org.slf4j.LoggerFactory
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.TwitchSettings
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.max

/**
 * Schreibt und liest die Stream-Historie ([TwitchStreamSession]).
 *
 * > **Diese Klasse ist die einzige Quelle für alles Historische.** Twitch gibt vergangene
 * > Zuschauerzahlen nicht an Dritte heraus (Analytics braucht einen Broadcaster-Token, wir fahren
 * > einen App-Token). Was hier nicht mitgeschrieben wird, ist dauerhaft weg — ein Backfill ist
 * > nicht möglich.
 *
 * Aufgerufen wird [record] **ausschliesslich** aus [TwitchRefreshScheduler], nicht aus
 * [TwitchEventService]: die ClientHelper-Events kommen unregelmässig (GoLive, Titelwechsel), und
 * ungleich verteilte Messpunkte würden die Ø-Zuschauer zu den ereignisreichen Momenten hin
 * verzerren. Der feste Scheduler-Takt liefert gleich gewichtete Samples.
 */
@Service
@Transactional
class TwitchSessionService(
    private val sessionRepository: TwitchStreamSessionRepository,
    private val settings: SettingsService,
) {

    private val logger = LoggerFactory.getLogger(TwitchSessionService::class.java)

    /**
     * Obergrenze für einen einzelnen Messabstand. Ohne diesen Deckel würde ein Panel-Ausfall (oder
     * ein Stream, der schon vor dem Neustart lief) als durchgehende Streamzeit „mit unserem Titel"
     * durchgehen, obwohl in der Lücke niemand den Titel geprüft hat.
     *
     * Folge: [TwitchStreamSession.matchedSeconds] ist nach einer Lücke bewusst eine **Untergrenze**.
     * Die Gesamtdauer bleibt korrekt — die kommt aus `startedAt`/`endedAt`, nicht aus den Deltas.
     */
    private val maxGapSeconds: Long get() = settings.get(TwitchSettings.REFRESH_INTERVAL_SECONDS) * 3L

    /** Zwei Startzeiten innerhalb dieser Spanne gelten als derselbe Stream (Rundung, Zeitzonen). */
    private val sameSessionToleranceSeconds = 60L

    // ─── Schreiben ───────────────────────────────────────────────────────────

    /**
     * Eine Messung verbuchen. [snapshot] `null` bedeutet offline.
     *
     * [titleMatches] wird vom Aufrufer bestimmt (`TwitchNotifyConfigService.titleMatches`) — der
     * Service kennt die Whitelist bewusst nicht, sonst hinge die Aufzeichnung an der
     * Benachrichtigungs-Config.
     */
    fun record(streamer: TwitchStreamer, snapshot: TwitchStreamSnapshot?, titleMatches: Boolean) {
        val now = utcNow()
        val open = sessionRepository.findByStreamerAndEndedAtIsNull(streamer).orElse(null)

        if (snapshot == null) {
            open?.let { close(it) }
            return
        }

        val startedAt = snapshot.startedAt ?: open?.startedAt ?: now

        // Anderer Stream im selben Poll-Fenster (kurz aus und wieder an): alte Session abschliessen.
        if (open != null && !isSameSession(open.startedAt, startedAt)) {
            close(open)
            sessionRepository.save(newSession(streamer, snapshot, startedAt, titleMatches, now))
            return
        }

        if (open == null) {
            sessionRepository.save(newSession(streamer, snapshot, startedAt, titleMatches, now))
            return
        }

        sessionRepository.save(open.apply { addSample(snapshot, titleMatches, now) })
    }

    /**
     * Sessions eines gelöschten Streamers wegräumen — `ddl-auto=update` räumt nie auf, und ohne
     * den Streamer wären die Zeilen nicht mehr zuzuordnen.
     */
    fun deleteFor(streamer: TwitchStreamer) = sessionRepository.deleteByStreamer(streamer)

    private fun newSession(
        streamer: TwitchStreamer,
        snapshot: TwitchStreamSnapshot,
        startedAt: LocalDateTime,
        titleMatches: Boolean,
        now: LocalDateTime,
    ): TwitchStreamSession {
        // lastSeenAt startet auf startedAt: der erste Messabstand wird dann beim nächsten Tick
        // gebildet und vom maxGap-Deckel begrenzt, falls der Stream schon länger lief.
        val session = TwitchStreamSession(
            streamer = streamer,
            startedAt = startedAt,
            lastSeenAt = startedAt,
            firstTitle = snapshot.title,
            lastTitle = snapshot.title,
            lastGame = snapshot.gameName,
        )
        session.addSample(snapshot, titleMatches, now)
        logger.debug("New stream session for '{}' from {}", streamer.loginName, startedAt)
        return session
    }

    private fun close(session: TwitchStreamSession) {
        // endedAt = lastSeenAt, nicht `now`: der Stream endete irgendwann zwischen der letzten
        // bestätigten Sichtung und jetzt. Die Sichtung ist der belastbare Wert.
        session.endedAt = session.lastSeenAt
        sessionRepository.save(session)
    }

    private fun TwitchStreamSession.addSample(
        snapshot: TwitchStreamSnapshot,
        titleMatches: Boolean,
        now: LocalDateTime,
    ) {
        val delta = Duration.between(lastSeenAt, now).seconds.coerceIn(0, maxGapSeconds)

        lastTitle = snapshot.title
        lastGame = snapshot.gameName
        lastSeenAt = now

        viewerSum += snapshot.viewerCount
        viewerSamples += 1
        peakViewers = max(peakViewers, snapshot.viewerCount)

        if (!titleMatches) return

        matched = true
        matchedSeconds += delta
        matchedViewerSum += snapshot.viewerCount
        matchedViewerSamples += 1
        matchedPeakViewers = max(matchedPeakViewers, snapshot.viewerCount)
    }

    private fun isSameSession(a: LocalDateTime, b: LocalDateTime): Boolean =
        Duration.between(a, b).abs().seconds <= sameSessionToleranceSeconds

    // ─── Lesen ───────────────────────────────────────────────────────────────

    /** Sessions der Woche `[from, to)` — absteigend, also die jüngste zuerst. */
    @Transactional(readOnly = true)
    fun sessionsBetween(streamer: TwitchStreamer, from: LocalDateTime, to: LocalDateTime): List<TwitchStreamSession> =
        sessionRepository.findByStreamerAndStartedAtGreaterThanEqualAndStartedAtLessThanOrderByStartedAtDesc(
            streamer, from, to,
        )

    @Transactional(readOnly = true)
    fun weekStats(streamer: TwitchStreamer, from: LocalDateTime, to: LocalDateTime): TwitchWeekStats =
        TwitchWeekStats.aggregate(sessionsBetween(streamer, from, to))

    @Transactional(readOnly = true)
    fun recentSessions(streamer: TwitchStreamer, limit: Int): List<TwitchStreamSession> =
        sessionRepository.findByStreamerOrderByStartedAtDesc(streamer, PageRequest.of(0, limit))

    /**
     * Die jüngste Session — `running` unterscheidet „läuft gerade" von „zuletzt beendet am".
     * `null`, solange für den Streamer noch nichts aufgezeichnet wurde.
     */
    @Transactional(readOnly = true)
    fun lastSession(streamer: TwitchStreamer): TwitchStreamSession? =
        sessionRepository.findFirstByStreamerOrderByStartedAtDesc(streamer).orElse(null)
}
