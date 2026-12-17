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
 * One change to a faction record: who set which field from which value to which, and when. Feeds the
 * "history" tab.
 *
 * **Deliberately its own table instead of Hibernate Envers**: Envers versions whole rows and turns "who
 * changed the leadership" into a diff over `_aud` tables. Here exactly what the history shows is stored,
 * one readable row per change.
 *
 * [label], [oldValue] and [newValue] are stored language-neutral: the label as a token of [field], dates as ISO,
 * enum values as tokens of their `labelKey`; `FactionAuditService.getForFaction` shows them in the reader's
 * language. Rows from before hold German texts (`dd.MM.yyyy`, `displayName`), which it translates too.
 */
@Entity
data class FactionAuditEntry(
    @ManyToOne
    var faction: Faction? = null,
    /** Technical field name (`leadership`, `status`, …), for filters and icon choice. */
    var field: String = "",
    /** Label of the field, stored language-neutral (see class KDoc). */
    var label: String = "",
    @Column(length = Length.LONG32)
    var oldValue: String? = null,
    @Column(length = Length.LONG32)
    var newValue: String? = null,
    /**
     * Who triggered the change: **`User`, not `WebUser`**, like all other action histories
     * (`UserWarn.fromUser`, `SecurityWhitelist.whitelistedBy`).
     *
     * `null` = **happened automatically** (bot/system), shown as "System" in the history. `WebUser` could not
     * express that: automatic actions have no panel account.
     */
    @ManyToOne
    var changedBy: User? = null,
    var changedAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FactionAuditEntry) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionAuditEntry(id=$id, field=$field, changedAt=$changedAt)"
}
