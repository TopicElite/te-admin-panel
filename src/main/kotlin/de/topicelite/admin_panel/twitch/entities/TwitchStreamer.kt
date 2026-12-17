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
    /** Twitch login, always lower case as Helix expects. */
    @Column(unique = true)
    var loginName: String = "",
    var displayName: String = "",
    /** Helix user ID; stable across renames. */
    var twitchUserId: String = "",
    @Column(length = 512)
    var profileImageUrl: String = "",
    var enabled: Boolean = true,

    /**
     * Discord user, not WebUser: streamers are community members and usually have no panel account.
     * Without a link there is no target for the live role, but the post still appears.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    var user: User? = null,

    /**
     * `null` = not rated yet, deliberately no default (see [TwitchCreatorTier]). Stored as VARCHAR so
     * a new value does not shift existing rows.
     */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var tier: TwitchCreatorTier? = null,

    var note: String = "",

    /** Created in the panel; not to be confused with [twitchCreatedAt]. */
    var createdAt: LocalDateTime = utcNow(),

    /**
     * Creation date of the Twitch account (Helix `Get Users` → `created_at`). Nullable for older rows;
     * the detail page fills it in once.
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
