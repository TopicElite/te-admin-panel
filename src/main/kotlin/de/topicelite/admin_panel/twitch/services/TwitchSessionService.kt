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
 * Stream history ([TwitchStreamSession]).
 *
 * The only source of historical data: Twitch does not expose past viewer counts to an app token
 * (analytics needs a broadcaster token), so anything not recorded here is lost for good.
 *
 * [record] is called only from [TwitchRefreshScheduler], never from [TwitchEventService]: events arrive
 * irregularly and would skew average viewers towards eventful moments. The fixed interval gives equally
 * weighted samples.
 */
@Service
@Transactional
class TwitchSessionService(
    private val sessionRepository: TwitchStreamSessionRepository,
    private val settings: SettingsService,
) {

    private val logger = LoggerFactory.getLogger(TwitchSessionService::class.java)

    /**
     * Cap for a single sample gap. Without it, panel downtime (or a stream already running before a
     * restart) would count as matched-title time although nobody checked the title meanwhile.
     *
     * So [TwitchStreamSession.matchedSeconds] is a lower bound after a gap. The total duration stays
     * correct since it comes from `startedAt`/`endedAt`, not from the gaps.
     */
    private val maxGapSeconds: Long get() = settings.get(TwitchSettings.REFRESH_INTERVAL_SECONDS) * 3L

    /** Two start times within this span are the same stream (rounding, time zones). */
    private val sameSessionToleranceSeconds = 60L

    // ─── Write ───────────────────────────────────────────────────────────────

    /**
     * Records one sample; [snapshot] `null` means offline.
     *
     * The caller decides [titleMatches]: this service does not know the whitelist, so recording does not
     * depend on the notification config.
     */
    fun record(streamer: TwitchStreamer, snapshot: TwitchStreamSnapshot?, titleMatches: Boolean) {
        val now = utcNow()
        val open = sessionRepository.findByStreamerAndEndedAtIsNull(streamer).orElse(null)

        if (snapshot == null) {
            open?.let { close(it) }
            return
        }

        val startedAt = snapshot.startedAt ?: open?.startedAt ?: now

        // Different stream within one poll window (briefly off and on again): close the old session.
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

    /** Removes sessions of a deleted streamer; without the streamer they could not be attributed. */
    fun deleteFor(streamer: TwitchStreamer) = sessionRepository.deleteByStreamer(streamer)

    private fun newSession(
        streamer: TwitchStreamer,
        snapshot: TwitchStreamSnapshot,
        startedAt: LocalDateTime,
        titleMatches: Boolean,
        now: LocalDateTime,
    ): TwitchStreamSession {
        // lastSeenAt starts at startedAt: the first gap is taken on the next tick and capped by
        // maxGap if the stream was already running for a while.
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
        // endedAt = lastSeenAt, not `now`: the stream ended somewhere between the last confirmed
        // sighting and now, and the sighting is the reliable value.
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

    // ─── Read ────────────────────────────────────────────────────────────────

    /** Sessions of the week `[from, to)`, newest first. */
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

    /** Latest session (`running` tells live from finished); `null` while nothing was recorded. */
    @Transactional(readOnly = true)
    fun lastSession(streamer: TwitchStreamer): TwitchStreamSession? =
        sessionRepository.findFirstByStreamerOrderByStartedAtDesc(streamer).orElse(null)
}
