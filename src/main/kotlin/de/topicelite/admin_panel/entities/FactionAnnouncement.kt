package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.AnnouncementKind
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Public faction announcement: the text that goes out (the faction information channel).
 *
 * **Own entity instead of derived from warn/dissolution.** The public text is editorial: different wording,
 * no internal reasons, editable and withdrawable on its own. There are announcements without an internal
 * case and internal cases without announcement; [sourceWarn] / [sourceAlliance] record the link where
 * there is one.
 */
@Entity
data class FactionAnnouncement(
    /** `null` = general notice not tied to a specific faction. */
    @ManyToOne
    var faction: Faction? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var kind: AnnouncementKind = AnnouncementKind.OTHER,
    var title: String = "",
    @Column(length = Length.LONG32)
    var body: String = "",
    var publishedAt: LocalDateTime = utcNow(),
    @ManyToOne
    var sourceWarn: FactionWarn? = null,
    @ManyToOne
    var sourceAlliance: FactionAlliance? = null,
    @ManyToOne
    var createdBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    /**
     * Set once the text was posted to Discord; also the lock against publishing twice (`null` = not out
     * yet). Stays `null` on instances that do not send to Discord ([NotificationService]).
     */
    var discordMessageId: Long? = null,
    var publishedToDiscordAt: LocalDateTime? = null,
    @ManyToOne
    var publishedToDiscordBy: WebUser? = null,
    @Column(nullable = false)
    var withdrawn: Boolean = false,
    var withdrawnAt: LocalDateTime? = null,
    @ManyToOne
    var withdrawnBy: WebUser? = null,
    @Column(length = Length.LONG32)
    var withdrawnReason: String? = null,
    /**
     * Discord message this entry came from in the one-time import. For imported announcements it is the
     * **same** message as [discordMessageId]: the entry mirrors an already published post.
     *
     * Also the idempotency key: the import skips messages that already have an entry, so it can be
     * repeated safely.
     */
    var sourceMessageId: Long? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FactionAnnouncement) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionAnnouncement(id=$id, kind=$kind, title=$title)"
}
