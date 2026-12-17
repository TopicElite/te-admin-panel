package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.SentEmbedSource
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
 * A Discord message sent via the embed builder or the Discord changelog (or imported later), with message
 * ID so it can be changed later via `editMessageById`.
 *
 * [componentsJson] has the same format as `EmbedTemplate.componentsJson` (JSON array of builder blocks).
 * When editing, Discord is the truth; the stored state is only a fallback.
 */
@Entity
@Table(name = "sent_embed")
data class SentEmbed(
    var channelId: Long = 0L,
    /** Channel name at send time, with leading `#`. */
    var channelName: String = "",
    @Column(unique = true, nullable = false)
    var messageId: Long = 0L,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var source: SentEmbedSource = SentEmbedSource.BUILDER,
    /** Display name in the list: entered when sending, otherwise the first text line. */
    var title: String = "",
    var accentColor: String = "#5865F2",
    @Column(length = Length.LONG32)
    var componentsJson: String = "[]",
    /** Template it was sent from; informational only, no FK. */
    var templateId: Long? = null,
    /** `null` for imported messages. */
    @ManyToOne
    var createdBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    var editedAt: LocalDateTime? = null,
    @ManyToOne
    var editedBy: WebUser? = null,
    /** Discord reported `UNKNOWN_MESSAGE` on edit: the message was deleted there. */
    @Column(nullable = false)
    var deletedInDiscord: Boolean = false,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SentEmbed) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "SentEmbed(id=$id, messageId=$messageId, source=$source)"
}
