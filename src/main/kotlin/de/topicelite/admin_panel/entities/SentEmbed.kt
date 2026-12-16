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
 * Eine Discord-Nachricht, die über den Embed Builder oder den Discord-Changelog gesendet (oder
 * nachträglich importiert) wurde — mit Message-ID, damit sie später per `editMessageById` geändert
 * werden kann.
 *
 * [componentsJson] hat dasselbe Format wie `EmbedTemplate.componentsJson` (JSON-Array der
 * Builder-Blöcke). Beim Bearbeiten ist Discord die Wahrheit; der gespeicherte Stand ist nur Fallback.
 */
@Entity
@Table(name = "sent_embed")
data class SentEmbed(
    var channelId: Long = 0L,
    /** Kanalname zum Zeitpunkt des Sendens, mit führendem `#`. */
    var channelName: String = "",
    @Column(unique = true, nullable = false)
    var messageId: Long = 0L,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var source: SentEmbedSource = SentEmbedSource.BUILDER,
    /** Anzeigename in der Liste: beim Senden eingegeben, sonst die erste Textzeile. */
    var title: String = "",
    var accentColor: String = "#5865F2",
    @Column(length = Length.LONG32)
    var componentsJson: String = "[]",
    /** Vorlage, aus der gesendet wurde — reine Info, kein FK. */
    var templateId: Long? = null,
    /** `null` bei importierten Nachrichten. */
    @ManyToOne
    var createdBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    var editedAt: LocalDateTime? = null,
    @ManyToOne
    var editedBy: WebUser? = null,
    /** Beim Bearbeiten meldete Discord `UNKNOWN_MESSAGE` — die Nachricht wurde dort gelöscht. */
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
