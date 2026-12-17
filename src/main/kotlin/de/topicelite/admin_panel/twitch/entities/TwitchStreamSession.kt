package de.topicelite.admin_panel.twitch.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * A finished or running stream session, the only source of historical data. [TwitchStreamState] holds
 * only the current state and resets `viewerCount` and `startedAt` when going offline.
 *
 * One aggregate per session instead of one row per sample: no report needs the individual values.
 *
 * Viewer counts cannot be fetched from Twitch afterwards (analytics needs a broadcaster token), so
 * anything not recorded here is lost.
 */
@Entity
@Table(
    name = "twitch_stream_sessions",
    indexes = [Index(name = "idx_twitch_session_streamer_start", columnList = "streamer_id,startedAt")],
)
class TwitchStreamSession(

    @ManyToOne(fetch = FetchType.LAZY)
    var streamer: TwitchStreamer = TwitchStreamer(),

    /**
     * Start time from Helix (`started_at`), not our first sample, so the total duration is exact even if
     * the stream was noticed late. Also the identity: a different `startedAt` is a different stream.
     */
    var startedAt: LocalDateTime = utcNow(),

    /** null = still running. */
    var endedAt: LocalDateTime? = null,

    /**
     * Time of the last sample; becomes [endedAt] on close. The stream ended between this sample and the
     * first one that no longer saw it, so the last confirmed sighting is the reliable lower bound.
     */
    var lastSeenAt: LocalDateTime = utcNow(),

    @Column(length = Length.LONG32)
    var firstTitle: String = "",
    @Column(length = Length.LONG32)
    var lastTitle: String = "",
    var lastGame: String = "",

    /**
     * Seconds the title matched the whitelist, summed from sample gaps rather than `startedAt`/`endedAt`
     * because the title can change mid-stream.
     */
    var matchedSeconds: Long = 0,

    /** Whether the title ever matched; counts for streams with a matching title. */
    var matched: Boolean = false,

    var peakViewers: Int = 0,
    var viewerSum: Long = 0,
    var viewerSamples: Int = 0,

    var matchedPeakViewers: Int = 0,
    var matchedViewerSum: Long = 0,
    var matchedViewerSamples: Int = 0,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Running sessions count up to the last sighting, never up to now. */
    val effectiveEnd: LocalDateTime get() = endedAt ?: lastSeenAt

    val running: Boolean get() = endedAt == null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TwitchStreamSession) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
