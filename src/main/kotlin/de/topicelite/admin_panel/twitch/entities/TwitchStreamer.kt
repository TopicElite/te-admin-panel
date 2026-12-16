package de.topicelite.admin_panel.twitch.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.twitch.enums.TwitchCreatorTier
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
@Table(name = "twitch_streamers")
class TwitchStreamer(
    /** Twitch-Login, immer lowercase — Helix erwartet ihn so. */
    @Column(unique = true)
    var loginName: String = "",
    var displayName: String = "",
    /** Helix-User-ID: bleibt auch bei einem Rename stabil. */
    var twitchUserId: String = "",
    @Column(length = 512)
    var profileImageUrl: String = "",
    var enabled: Boolean = true,

    /**
     * Discord-User, nicht WebUser: Streamer sind Community-Mitglieder und haben in der Regel
     * keinen Panel-Account. Ohne Verknüpfung gibt es kein Ziel für die Live-Rolle — der Post
     * erscheint trotzdem.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    var user: User? = null,

    /**
     * Creator-Stufe. `null` = noch nicht eingestuft — bewusst kein Default, siehe
     * [TwitchCreatorTier]. VARCHAR statt Ordinal, damit ein neuer Wert die Bestandszeilen
     * nicht verschiebt (Projektkonvention wegen stale CHECK-Constraints).
     */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var tier: TwitchCreatorTier? = null,

    var note: String = "",

    /** Anlage im Panel — nicht zu verwechseln mit [twitchCreatedAt]. */
    var createdAt: LocalDateTime = utcNow(),

    /**
     * Erstellungsdatum des Twitch-Accounts (Helix `Get Users` → `created_at`). Nullable, weil
     * Bestandszeilen von vor v1.49.0 es nicht haben — die Detailseite zieht es dann einmalig nach.
     */
    var twitchCreatedAt: LocalDateTime? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TwitchStreamer) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
