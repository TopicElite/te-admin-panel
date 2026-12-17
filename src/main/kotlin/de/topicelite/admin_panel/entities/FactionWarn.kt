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
 * Faction warn ("X hereby receives its 2nd faction warn, duration 30 days").
 *
 * **Warns are NEVER deleted.** Expired ones stay as history and keep counting, which is what "this is
 * their 3rd warn" relies on. There is no cleanup job and no persisted "expired" flag: only [expiresAt]
 * against `now` decides (pattern of [UserTempBan]).
 *
 * **The running number is not stored either**; `FactionWarnService.getWarns()` computes it from the history
 * sorted by [issuedAt]. A persisted counter would break when a warn is backdated or revoked as a mistake.
 * Revoked warns get no number and do not count, so the numbering heals itself after a revoke.
 */
@Entity
data class FactionWarn(
    @ManyToOne
    var faction: Faction? = null,
    @Column(length = Length.LONG32)
    var reason: String = "",
    /** Only for the "duration: 30 days" label. [expiresAt] decides the expiry. */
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
        if (other !is FactionWarn) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionWarn(id=$id, expiresAt=$expiresAt, revoked=$revoked)"
}
