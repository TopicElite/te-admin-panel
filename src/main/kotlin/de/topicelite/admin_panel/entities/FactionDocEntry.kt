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
 * Internal documentation entry of the faction team (meeting notes, remarks).
 *
 * **n:m to [Faction], not 1:n**: entries often concern several factions, and 1:n would need a duplicate
 * per faction with two truths when editing.
 *
 * [entryDate] is the *business* date (when the meeting took place), [createdAt] the technical one;
 * entries are often recorded days later.
 *
 * Only soft-deleted ([deleted]) because documentation is history (pattern of [UserNote]).
 */
@Entity
data class FactionDocEntry(
    var title: String = "",
    @Column(length = Length.LONG32)
    var body: String = "",
    /** Business date of the event, not the time of recording. */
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
     * Discord message this entry came from in the one-time import; `null` = created in the panel.
     *
     * Also the idempotency key: the import skips messages that already have an entry, so it can be
     * repeated safely.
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
