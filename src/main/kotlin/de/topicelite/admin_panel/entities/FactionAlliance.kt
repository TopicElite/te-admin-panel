package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.AllianceStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Bündnis zwischen zwei Fraktionen („Syndikat x Toyami — eingereicht 05.06., genehmigt 05.06.").
 *
 * **Zwei FKs statt n:m.** Ein Bündnis ist fachlich immer genau ein Paar; eine Zwischentabelle
 * würde Dreier-Bündnisse zulassen, die es nicht gibt, und „alle Bündnisse von X" zum Umweg machen.
 * So ist es ein `WHERE factionA = :f OR factionB = :f`.
 *
 * Das Paar wird beim Anlegen im Service deterministisch sortiert (kleinere `id` → [factionA]),
 * sonst entstehen A/B- und B/A-Duplikate, die kein Duplikat-Check mehr findet.
 */
@Entity
data class FactionAlliance(
    @ManyToOne
    var factionA: Faction? = null,
    @ManyToOne
    var factionB: Faction? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: AllianceStatus = AllianceStatus.SUBMITTED,
    var submittedAt: LocalDate? = null,
    var approvedAt: LocalDate? = null,
    var endedAt: LocalDate? = null,
    /** Auflagen als Freitext („Reines Geschäftsbündnis — keine gemeinsamen Aktionen gegen das PD"). */
    @Column(length = Length.LONG32)
    var conditions: String? = null,
    @Column(length = Length.LONG32)
    var endedReason: String? = null,
    @ManyToOne
    var createdBy: WebUser? = null,
    @ManyToOne
    var decidedBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    /**
     * Discord-Nachricht, aus der dieser Eintrag beim einmaligen Import stammt.
     *
     * `null` = im Panel angelegt.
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
        if (other !is FactionAlliance) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionAlliance(id=$id, status=$status)"
}
