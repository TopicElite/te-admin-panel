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
 * Laufender Zustand je Streamer inkl. Referenz auf die gepostete Discord-Nachricht.
 * Ohne persistierte [messageIdLong] liesse sich die Nachricht nach einem Panel-Neustart
 * weder editieren noch löschen.
 */
@Entity
@Table(name = "twitch_stream_states")
class TwitchStreamState(
    @OneToOne(fetch = FetchType.LAZY)
    var streamer: TwitchStreamer = TwitchStreamer(),

    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: TwitchStreamStatus = TwitchStreamStatus.OFFLINE,

    /** null = aktuell nichts gepostet. */
    var messageIdLong: Long? = null,

    /**
     * Channel der bestehenden Nachricht. Bewusst pro State gespeichert: wird der Channel in der
     * Config gewechselt, liegt die alte Nachricht noch im alten Channel und muss dort auch
     * editiert/gelöscht werden.
     */
    var channelIdLong: Long? = null,

    @Column(length = Length.LONG32)
    var currentTitle: String = "",
    var currentGame: String = "",
    var viewerCount: Int = 0,
    @Column(length = 512)
    var thumbnailUrl: String = "",

    var startedAt: LocalDateTime? = null,
    /** Gesetzt beim ersten Post einer Session — verhindert erneutes Pingen beim Repost. */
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
