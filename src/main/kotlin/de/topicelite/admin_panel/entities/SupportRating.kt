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
 * Bewertungsanfrage an einen Spieler nach einem Voice-Support — und, sobald [stars] gesetzt ist,
 * die Bewertung selbst.
 *
 * Eine Zeile je (Kanal, Spieler). Beim Voice-Support ist [channelIdLong] der Temp-Kanal (eine
 * eigene Sitzungs-Entity gibt es nicht), beim Ticket der Ticket-Kanal. Die Teamler, denen die
 * Bewertung angerechnet wird, stehen in [SupportRatingSupporter] — bei einer Team-Bewertung
 * ([teamRating]) bewusst niemand.
 *
 * Löschen im Panel setzt [deleted]; die Zeile bleibt, zählt aber nirgends mehr.
 */
@Entity
@Table(name = "support_rating")
data class SupportRating(
    var channelIdLong: Long = 0,
    /** SQL-Defaults an den vier Ticket-Feldern: die Spalten kamen nachträglich auf die Tabelle. */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var source: SupportRatingSource = SupportRatingSource.VOICE,
    var ticketId: Long? = null,
    var ticketNumber: Long? = null,
    /** Label der Ticket-Kategorie zum Zeitpunkt des Schließens. */
    var ticketCategory: String? = null,
    /** Ticket einer Team-Kategorie: zählt für die Kategorie, nicht für eine Person. */
    var teamRating: Boolean = false,
    var playerDiscordIdLong: Long = 0,
    /** Anzeigename zum Zeitpunkt der Anfrage — der Spieler kann den Server später verlassen. */
    var playerName: String = "",
    /** `null`, solange der Thread noch nicht erstellt ist (oder nie erstellt werden konnte). */
    var threadIdLong: Long? = null,
    var messageIdLong: Long? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: SupportRatingStatus = SupportRatingStatus.OPEN,
    var stars: Int? = null,
    // Eigener Spaltenname: COMMENT ist in MariaDB ein Schlüsselwort.
    @Column(name = "comment_text", length = Length.LONG32)
    var comment: String? = null,
    /**
     * „Problem gelöst?" aus dem Bewertungs-Formular. `null` = Formular nie abgeschickt (nur Sterne
     * per Button, alter Client oder Bestand vor dem Formular).
     */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var resolution: SupportRatingResolution? = null,
    /** Stichworte aus dem Formular: Enum-Namen von `SupportRatingTag`, kommagetrennt; leer = keine. */
    var tags: String = "",
    /** Support-Ende. Basis für die Frist und für die Zuordnung zu Woche/Monat. */
    var createdAt: LocalDateTime = utcNow(),
    var ratedAt: LocalDateTime? = null,
    /** 0–3: wie viele der Erinnerungen (24 h, 48 h, 60 h) schon raus sind. */
    var remindersSent: Int = 0,
    /** `null` = der Thread existiert noch und der Scheduler muss ihn im Blick behalten. */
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
