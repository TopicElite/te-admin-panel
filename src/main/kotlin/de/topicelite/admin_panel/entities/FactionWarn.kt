package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Fraktionswarn („X erhält hiermit ihren 2. Fraktionswarn, Warndauer 30 Tage").
 *
 * **Warns werden NIE gelöscht.** Abgelaufene bleiben als Historie stehen und zählen weiter mit —
 * genau darauf stützt sich die Aussage „das ist ihr 3. Warn". Es gibt weder einen Cleanup-Job
 * noch ein persistiertes „abgelaufen"-Flag: maßgeblich ist allein [expiresAt] gegen `now`
 * (Muster [UserTempBan]).
 *
 * **Die laufende Nummer wird ebenfalls nicht gespeichert**, sondern in
 * `FactionWarnService.getWarns()` aus der nach [issuedAt] sortierten Historie berechnet.
 * Ein persistierter Zähler bräche, sobald ein Warn nachträglich mit älterem Datum nachgetragen
 * oder als Fehleintrag aufgehoben wird. Aufgehobene Warns bekommen keine Nummer und zählen
 * nicht mit — dadurch heilt sich die Nummerierung nach einem Revoke selbst.
 */
@Entity
data class FactionWarn(
    @ManyToOne
    var faction: Faction? = null,
    @Column(length = Length.LONG32)
    var reason: String = "",
    /** Nur für das Label „Warndauer: 30 Tage". Maßgeblich für den Ablauf ist [expiresAt]. */
    var durationDays: Int = 14,
    var issuedAt: LocalDateTime = utcNow(),
    var expiresAt: LocalDateTime = utcNow().plusDays(14),
    @ManyToOne
    var issuedBy: WebUser? = null,
    @Column(nullable = false)
    var revoked: Boolean = false,
    var revokedAt: LocalDateTime? = null,
    @ManyToOne
    var revokedBy: WebUser? = null,
    @Column(length = Length.LONG32)
    var revokedReason: String? = null,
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
        if (other !is FactionWarn) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionWarn(id=$id, expiresAt=$expiresAt, revoked=$revoked)"
}
