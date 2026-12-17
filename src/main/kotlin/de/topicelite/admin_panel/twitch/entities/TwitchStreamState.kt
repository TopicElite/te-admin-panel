package de.topicelite.admin_panel.twitch.entities

import de.topicelite.admin_panel.twitch.enums.TwitchStreamStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Current state per streamer, including the posted Discord message. Without a persisted [messageIdLong]
 * the message could not be edited or deleted after a panel restart.
 */
@Entity
@Table(name = "twitch_stream_states")
class TwitchStreamState(
    @OneToOne(fetch = FetchType.LAZY)
    var streamer: TwitchStreamer = TwitchStreamer(),

    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: TwitchStreamStatus = TwitchStreamStatus.OFFLINE,

    /** null = nothing posted. */
    var messageIdLong: Long? = null,

    /**
     * Channel of the existing message, stored per state: after a config change the old message is still
     * in the old channel and must be edited or deleted there.
     */
    var channelIdLong: Long? = null,

    @Column(length = Length.LONG32)
    var currentTitle: String = "",
    var currentGame: String = "",
    var viewerCount: Int = 0,
    @Column(length = 512)
    var thumbnailUrl: String = "",

    var startedAt: LocalDateTime? = null,
    /** Set on the first post of a session; prevents pinging again on a repost. */
    var pingedAt: LocalDateTime? = null,
    var lastUpdatedAt: LocalDateTime? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TwitchStreamState) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
