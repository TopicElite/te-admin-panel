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
 * Öffentliche Fraktions-Bekanntmachung — der Text, der nach außen geht (heute: der
 * Fraktionsinformations-Channel).
 *
 * **Eigene Entity statt „aus Warn/Auflösung abgeleitet".** Der öffentliche Text ist redaktionell:
 * andere Formulierung, ohne interne Gründe, unabhängig editier- und zurückziehbar. Es gibt
 * Bekanntmachungen ohne internen Vorgang („X ist hiermit offiziell") und interne Vorgänge ohne
 * Bekanntmachung. [sourceWarn] / [sourceAlliance] halten den Bezug fest, wo es einen gibt.
 *
 * **Erweiterungspunkt Discord:** aktuell wird nichts gepostet, der fertige Text steht als
 * Vorschau zum Kopieren in der UI. Zum Nachrüsten reichen drei Dinge: ein Feld
 * `discordMessageId: Long?` hier, ein Ereignis in `ChannelBindingEvent` und eine
 * `NotificationService`-Methode, die `FactionAnnouncementService.buildAnnouncementText()`
 * aufruft — diese Funktion existiert bereits und ist frei von Seiteneffekten.
 */
@Entity
data class FactionAnnouncement(
    /** `null` = allgemeine Meldung ohne Bezug auf eine bestimmte Fraktion. */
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
     * Gesetzt, sobald der Text nach Discord gepostet wurde. Dient zugleich als Sperre gegen
     * doppeltes Veröffentlichen — `null` heißt „noch nicht draußen".
     *
     * Bleibt auf Dev immer `null`: [NotificationService] postet nur, wenn die Instanz an Discord sendet.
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
     * Discord-Nachricht, aus der dieser Eintrag beim einmaligen Import stammt.
     *
     * Bei importierten Bekanntmachungen ist dies **dieselbe** Nachricht wie [discordMessageId]: der Eintrag bildet einen bereits veröffentlichten Post ab.
     *
     * Zugleich der Idempotenz-Schlüssel: der Import überspringt Nachrichten, zu denen schon ein
     * Eintrag existiert — er lässt sich damit gefahrlos wiederholen.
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
