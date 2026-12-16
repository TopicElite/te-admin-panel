package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.entities.User
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
data class Ticket(
    var textChannelId: Long,
    var messageId: Long,
    var number: Long,
    @ManyToOne
    var category: TicketCategory,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: TicketStatus = TicketStatus.OPENED,
    @ManyToOne
    var openedBy: User,
    var openedAt: LocalDateTime = utcNow(),
    @ManyToOne
    var claimedBy: User? = null,
    var claimedAt: LocalDateTime? = null,
    var closedAt: LocalDateTime? = null,
    @ManyToOne
    var closedBy: User? = null,
    var closedReason: String? = null,
    @Column(length = Length.LONG32)
    var transcriptPath: String? = null,
    var internalThreadId: Long? = null,
    var channelBaseName: String = "",
    var renamedAt: LocalDateTime? = null,
    var autoCloseAt: LocalDateTime? = null,
    var autoCloseSetAt: LocalDateTime? = null,
    var autoCloseReminderMessageId: Long? = null,
    var closeRequestMessageId: Long? = null,
    @Column(length = Length.LONG32)
    var closeRequestReason: String? = null,
    /** Hat ein Teamler (nicht der Eröffner) im Ticket geschrieben? Ohne das gibt es keine Bewertungsanfrage. */
    var teamReplied: Boolean = false,
    @ElementCollection(fetch = FetchType.EAGER)
    var additionalUserIds: MutableSet<Long> = mutableSetOf(),
    @ElementCollection(fetch = FetchType.EAGER)
    var additionalRoleIds: MutableSet<Long> = mutableSetOf(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Ticket) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
