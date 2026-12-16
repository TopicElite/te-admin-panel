package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.JoinTable
import jakarta.persistence.ManyToMany
import jakarta.persistence.ManyToOne
import java.time.LocalDate
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Interner Dokumentations-Eintrag des Fraktionsteams — der Ersatz für den Doku-Channel
 * („Gespräch Syndikat 14.05.", „Angezählt, dass …").
 *
 * **n:m zu [Faction], nicht 1:n.** Die Discord-Historie zeigt durchgängig Einträge, die mehrere
 * Fraktionen betreffen. Bei 1:n müsste man den Eintrag je Fraktion duplizieren und hätte beim
 * Nachbearbeiten zwei Wahrheiten.
 *
 * [entryDate] ist das *fachliche* Datum (wann das Gespräch war), [createdAt] das technische —
 * Nachträge werden oft Tage später erfasst.
 *
 * Gelöscht wird nur weich ([deleted]), weil Doku Historie ist (Muster [UserNote]).
 */
@Entity
data class FactionDocEntry(
    var title: String = "",
    @Column(length = Length.LONG32)
    var body: String = "",
    /** Fachliches Datum des Vorgangs — nicht der Erfassungszeitpunkt. */
    var entryDate: LocalDate = SystemTime.today(),
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "faction_doc_entry_factions",
        joinColumns = [JoinColumn(name = "doc_entry_id")],
        inverseJoinColumns = [JoinColumn(name = "faction_id")]
    )
    var factions: MutableSet<Faction> = mutableSetOf(),
    @ManyToOne
    var createdBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    @ManyToOne
    var editedBy: WebUser? = null,
    var editedAt: LocalDateTime? = null,
    @Column(nullable = false)
    var deleted: Boolean = false,
    @ManyToOne
    var deletedBy: WebUser? = null,
    var deletedAt: LocalDateTime? = null,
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
        if (other !is FactionDocEntry) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionDocEntry(id=$id, title=$title, entryDate=$entryDate)"
}
