package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.PostLoad
import jakarta.persistence.PostPersist
import jakarta.persistence.Table
import jakarta.persistence.Transient
import org.springframework.data.domain.Persistable
import java.time.LocalDateTime
import org.hibernate.Length

/**
 * Zwischenspeicher für Discord-Nachrichten, damit Bearbeiten- und Löschen-Logs den Inhalt zeigen
 * können — JDA liefert bei Update/Delete nur die neue Fassung bzw. nur die ID.
 *
 * **Natürliche ID:** `messageId` ist die Discord-Snowflake, nicht generiert, keine Sequence.
 * Geschrieben wird nur gepuffert vom [de.topicelite.admin_panel.discord.services.DiscordMessageCacheService];
 * die Aufbewahrung (1–30 Tage) räumt dessen nächtlicher Job ab. Inhalte erscheinen nur in den
 * Log-Kanälen, nie im Panel.
 *
 * **[Persistable]:** Bei vorgegebener ID hielte Spring Data jede Zeile für bestehend und
 * schickte vor jedem Insert ein SELECT (`merge`). Neue Objekte melden sich deshalb als neu;
 * geladene/gespeicherte nicht mehr, damit Bearbeitungen als UPDATE laufen.
 */
@Entity
@Table(
    name = "discord_message_cache",
    indexes = [Index(name = "idx_dmc_created_at", columnList = "created_at")],
)
class DiscordCachedMessage(
    @Id
    @Column(name = "message_id")
    var messageId: Long = 0,

    @Column(name = "channel_id")
    var channelId: Long = 0,

    @Column(name = "author_id")
    var authorId: Long = 0,

    @Column(name = "author_name", length = 100)
    var authorName: String = "",

    /** Bis 4000 Zeichen (Nitro-Limit). */
    @Column(length = Length.LONG32)
    var content: String = "",

    /** Je Anhang eine Zeile `dateiname|url` — CDN-Links laufen ab, geloggt wird nur der Name. */
    @Column(length = Length.LONG32)
    var attachments: String = "",

    /** UTC; Grundlage der Aufbewahrungsfrist. */
    @Column(name = "created_at")
    var createdAt: LocalDateTime = utcNow(),

    @Column(name = "edited_at")
    var editedAt: LocalDateTime? = null,
) : Persistable<Long> {
    @Transient
    private var isNewEntry: Boolean = true

    override fun getId(): Long = messageId

    override fun isNew(): Boolean = isNewEntry

    @PostLoad
    @PostPersist
    fun markNotNew() {
        isNewEntry = false
    }

    /** Losgelöste Kopie — Lookups geben nie das Objekt aus dem Schreibpuffer heraus. */
    fun copy(): DiscordCachedMessage =
        DiscordCachedMessage(messageId, channelId, authorId, authorName, content, attachments, createdAt, editedAt)

    /** Nur die Dateinamen der Anhänge (die URLs sind signiert und verfallen). */
    fun attachmentNames(): List<String> =
        attachments.lines().filter { it.isNotBlank() }.map { it.substringBefore('|') }
}
