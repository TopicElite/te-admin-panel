package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * **Nur die manuell verknüpften** Mitglieder einer Fraktion.
 *
 * Mitglieder, die über den Job der Fraktion kommen, werden hier bewusst **nicht** gespiegelt —
 * die kommen live aus der FiveM-Game-DB (`FiveMFactionQueryService.getMembersByJob`). Diese
 * Tabelle existiert für die illegalen Fraktionen, für die es keinen Job gibt, und für
 * Sonderfälle (Charakter gehört zur Fraktion, trägt aber einen anderen Job).
 *
 * [characterName] ist ein bewusster Snapshot: benennt sich der Charakter um oder verschwindet er
 * aus der Game-DB, bleibt die Verknüpfung lesbar statt zur ID-Leiche zu werden.
 */
@Entity
@Table(
    name = "faction_member",
    uniqueConstraints = [UniqueConstraint(columnNames = ["faction_id", "character_identifier"])]
)
data class FactionMember(
    @ManyToOne
    var faction: Faction? = null,
    /** FiveM `users.identifier`, Format `char{n}:{hash}`. */
    @Column(name = "character_identifier")
    var characterIdentifier: String = "",
    /** Snapshot des Namens zum Zeitpunkt der Verknüpfung. */
    var characterName: String = "",
    /** Freie Rollenbezeichnung ("Boss", "Vize", "Prospect"). */
    var roleLabel: String? = null,
    @Column(length = Length.LONG32)
    var note: String? = null,
    @ManyToOne
    var addedBy: WebUser? = null,
    var addedAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FactionMember) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionMember(id=$id, identifier=$characterIdentifier)"
}
