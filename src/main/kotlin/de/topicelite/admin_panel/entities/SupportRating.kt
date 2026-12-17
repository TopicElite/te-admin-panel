package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.SupportRatingResolution
import de.topicelite.admin_panel.enums.SupportRatingSource
import de.topicelite.admin_panel.enums.SupportRatingStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Rating request to a player after a voice support or ticket, and once [stars] is set, the rating itself.
 *
 * One row per (channel, player). For voice support [channelIdLong] is the temp channel (there is no
 * session entity), for tickets the ticket channel. The staff credited with the rating are in
 * [SupportRatingSupporter]; for a team rating ([teamRating]) deliberately nobody.
 *
 * Deleting in the panel sets [deleted]; the row stays but no longer counts anywhere.
 */
@Entity
@Table(name = "support_rating")
data class SupportRating(
    var channelIdLong: Long = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var source: SupportRatingSource = SupportRatingSource.VOICE,
    var ticketId: Long? = null,
    var ticketNumber: Long? = null,
    /** Label of the ticket category at closing time. */
    var ticketCategory: String? = null,
    /** Ticket of a team category: counts for the category, not for a person. */
    var teamRating: Boolean = false,
    var playerDiscordIdLong: Long = 0,
    /** Display name at request time; the player may leave the server later. */
    var playerName: String = "",
    /** `null` while the thread is not created yet (or could never be created). */
    var threadIdLong: Long? = null,
    var messageIdLong: Long? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: SupportRatingStatus = SupportRatingStatus.OPEN,
    var stars: Int? = null,
    // Own column name: COMMENT is a keyword in MariaDB.
    @Column(name = "comment_text", length = Length.LONG32)
    var comment: String? = null,
    /**
     * "Problem solved?" from the rating form. `null` = form never submitted (stars via button only).
     */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var resolution: SupportRatingResolution? = null,
    /** Tags from the form: enum names of `SupportRatingTag`, comma-separated; empty = none. */
    var tags: String = "",
    /** End of support. Basis for the deadline and for assignment to week/month. */
    var createdAt: LocalDateTime = utcNow(),
    var ratedAt: LocalDateTime? = null,
    /** 0–3: how many of the reminders (24 h, 48 h, 60 h) are already out. */
    var remindersSent: Int = 0,
    /** `null` = the thread still exists and the scheduler must keep watching it. */
    var threadClosedAt: LocalDateTime? = null,
    var deleted: Boolean = false,
    @ManyToOne
    var deletedBy: User? = null,
    var deletedDateTime: LocalDateTime? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SupportRating) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "SupportRating(id=$id, status=$status, stars=$stars)"
}
