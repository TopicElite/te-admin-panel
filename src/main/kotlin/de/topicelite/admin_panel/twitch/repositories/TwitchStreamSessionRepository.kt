package de.topicelite.admin_panel.twitch.repositories

import de.topicelite.admin_panel.twitch.entities.TwitchStreamSession
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime
import java.util.Optional

interface TwitchStreamSessionRepository : JpaRepository<TwitchStreamSession, Long> {

    /** The running session; there is at most one per streamer. */
    fun findByStreamerAndEndedAtIsNull(streamer: TwitchStreamer): Optional<TwitchStreamSession>

    /**
     * Sessions of a calendar week, filtered by [TwitchStreamSession.startedAt]: a stream counts fully
     * in the week it started. Splitting would work for durations but not for average viewers, since
     * the aggregate columns cannot be divided between two weeks.
     */
    fun findByStreamerAndStartedAtGreaterThanEqualAndStartedAtLessThanOrderByStartedAtDesc(
        streamer: TwitchStreamer,
        from: LocalDateTime,
        to: LocalDateTime,
    ): List<TwitchStreamSession>

    fun findByStreamerOrderByStartedAtDesc(
        streamer: TwitchStreamer,
        pageable: Pageable,
    ): List<TwitchStreamSession>

    /** Latest session, finished or running. */
    fun findFirstByStreamerOrderByStartedAtDesc(streamer: TwitchStreamer): Optional<TwitchStreamSession>

    fun deleteByStreamer(streamer: TwitchStreamer)
}
