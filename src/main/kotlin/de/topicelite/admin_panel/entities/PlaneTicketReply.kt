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

/** Anlass eines Antwortvorschlags (Plane-Status). */
enum class PlaneTicketReplyKind { DEPLOYED, LIVE, REJECTED }

/** OPEN = wartet im internen Thread, SENT = beim Spieler, AUTO = automatisch gesendet (Kanal gelöscht), DISCARDED = verworfen. */
enum class PlaneTicketReplyStatus { OPEN, SENT, AUTO, DISCARDED }

/**
 * Antwortvorschlag an den Spieler, den `TicketPlaneService` bei Deployed / Auf Dem Live / Ablehnung
 * in den internen Thread legt. Liegt in der DB, damit die Knöpfe einen Neustart überleben und
 * „Bearbeiten“ den aktuellen Text vorbelegen kann.
 */
@Entity
data class PlaneTicketReply(
    var linkId: Long = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var kind: PlaneTicketReplyKind = PlaneTicketReplyKind.DEPLOYED,
    @Column(length = Length.LONG32)
    var text: String = "",
    /** Nachricht mit den Knöpfen im internen Thread (null bei AUTO). */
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
