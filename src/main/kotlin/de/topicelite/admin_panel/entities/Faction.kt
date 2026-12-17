package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.enums.FactionType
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
 * A faction (legal or illegal). Central record of faction management.
 *
 * **Members are NOT stored here.** They come from two sources merged by `FactionMemberService.getMembers()`:
 *  - via [jobName] live from the FiveM game DB (`users.job`, exact match)
 *  - linked manually via [FactionMember] (for illegal factions without a job)
 *
 * **Trial phase and build protection are fields, not an entity**: both belong to the founding and are
 * no recurring history. Each stores the *absolute end date* (pattern of [UserTempBan.endTimeStamp]);
 * expiry is computed during DTO mapping. **No scheduler** advances [status] automatically.
 */
@Entity
data class Faction(
    var name: String = "",
    /** Short name for compact displays ("IVMC", "CSO"). */
    var shortName: String? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var type: FactionType = FactionType.LEGAL,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: FactionStatus = FactionStatus.DRAFT,
    /**
     * FiveM `jobs.name`, **exact**, not a search pattern. `null` = no job binding (typical for illegal
     * factions).
     */
    var jobName: String? = null,
    /** Color dot in the faction list. */
    var color: String = "#818cf8",
    @Column(length = Length.LONG32)
    var description: String? = null,
    /** Leadership / contact persons as free text; deliberately no FK, it changes too often. */
    @Column(length = Length.LONG32)
    var leadership: String? = null,
    /**
     * Routes of the faction as free text (money laundering, drugs, …); only relevant and visible in the UI
     * for [FactionType.ILLEGAL].
     *
     * Switching to another type does **not** delete the value, it is only hidden: silently discarding data
     * is worse than a hidden field, and switching back to ILLEGAL restores it.
     */
    @Column(length = Length.LONG32)
    var routes: String? = null,
    /**
     * Location of the faction, usually the postal code of the property ("9288"); deliberately free text,
     * since some factions have none and others describe it instead.
     *
     * Applies to **every** faction type, unlike [routes] and [extraSlots].
     */
    var location: String? = null,
    /**
     * Purchased member slots **on top of** the base slots (setting `factions.base-slots`), at most
     * `factions.max-extra-slots`.
     *
     * Only meaningful for [FactionType.ILLEGAL]; like [routes] it is hidden, not reset, on a type change.
     *
     * Only the **purchase** is stored, not the total: base slots are a server-wide rule, and storing the sum
     * would require touching every row when the rule changes.
     */
    @Column(nullable = false)
    var extraSlots: Int = 0,
    /** Orphaned: same meaning as [officialSince], removed from UI and service; the column stays. */
    @Deprecated("Fachlich identisch mit officialSince — nicht mehr verwenden.")
    var foundedAt: LocalDate? = null,
    /** Date of official recognition. */
    var officialSince: LocalDate? = null,
    var trialStartAt: LocalDate? = null,
    /** Absolute end of the trial phase. Expiry is checked on the fly, never persisted. */
    var trialEndAt: LocalDate? = null,
    /** Absolute end of the build protection. */
    var buildProtectionEndAt: LocalDate? = null,
    var dissolvedAt: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var dissolvedReason: String? = null,
    @ManyToOne
    var dissolvedBy: WebUser? = null,
    @ManyToOne
    var createdBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    var updatedAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    // Kotlin's generated equals/hashCode would touch all properties, including the @ManyToOne proxies
    // (LazyInitializationException with open-in-view=false), and the hash would change around the flush.
    // Faction also sits in the MutableSet of FactionDocEntry's ManyToMany, where an unstable hash makes the
    // entry unfindable. Hence id only.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Faction) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "Faction(id=$id, name=$name, status=$status)"
}
