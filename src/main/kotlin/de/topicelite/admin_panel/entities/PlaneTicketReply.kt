package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/** Reason for a reply suggestion (Plane state). */
enum class PlaneTicketReplyKind { DEPLOYED, LIVE, REJECTED }

/** OPEN = waiting in the internal thread, SENT = with the player, AUTO = sent automatically (channel deleted), DISCARDED = discarded. */
enum class PlaneTicketReplyStatus { OPEN, SENT, AUTO, DISCARDED }

/**
 * Reply suggestion to the player that `TicketPlaneService` puts into the internal thread on deployed / live /
 * rejected. Stored in the DB so the buttons survive a restart and "edit" can prefill the current text.
 */
@Entity
data class PlaneTicketReply(
    var linkId: Long = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var kind: PlaneTicketReplyKind = PlaneTicketReplyKind.DEPLOYED,
    @Column(length = Length.LONG32)
    var text: String = "",
    /** Message with the buttons in the internal thread (null for AUTO). */
    var threadId: Long? = null,
    var messageId: Long? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var status: PlaneTicketReplyStatus = PlaneTicketReplyStatus.OPEN,
    var createdAt: LocalDateTime = utcNow(),
    var handledByDiscordIdLong: Long? = null,
    var handledAt: LocalDateTime? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
