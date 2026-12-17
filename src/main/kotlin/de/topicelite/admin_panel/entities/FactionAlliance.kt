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
 * Alliance between two factions.
 *
 * **Two FKs instead of n:m.** An alliance is always exactly one pair; a join table would allow three-way
 * alliances that do not exist and make "all alliances of X" a detour. This way it is
 * `WHERE factionA = :f OR factionB = :f`.
 *
 * The service sorts the pair deterministically on creation (smaller `id` → [factionA]); otherwise A/B and
 * B/A duplicates would slip past every duplicate check.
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
    /** Conditions as free text (e.g. "business alliance only, no joint actions against the PD"). */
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
        if (other !is FactionAlliance) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionAlliance(id=$id, status=$status)"
}
