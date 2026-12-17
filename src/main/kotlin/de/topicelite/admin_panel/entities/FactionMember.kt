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
 * **Only the manually linked** members of a faction.
 *
 * Members coming from the faction's job are deliberately **not** mirrored here; they come live from the
 * FiveM game DB (`FiveMFactionQueryService.getMembersByJob`). This table exists for illegal factions
 * without a job and for special cases (character belongs to the faction but has another job).
 *
 * [characterName] is a deliberate snapshot: if the character is renamed or disappears from the game DB,
 * the link stays readable instead of becoming a dangling ID.
 */
@Entity
@Table(
    name = "faction_member",
    uniqueConstraints = [UniqueConstraint(columnNames = ["faction_id", "character_identifier"])]
)
data class FactionMember(
    @ManyToOne
    var faction: Faction? = null,
    /** FiveM `users.identifier`, format `char{n}:{hash}`. */
    @Column(name = "character_identifier")
    var characterIdentifier: String = "",
    /** Snapshot of the name at link time. */
    var characterName: String = "",
    /** Free role label ("Boss", "Vice", "Prospect"). */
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
