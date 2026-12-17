package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.enums.BanMassRevokeStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * A mass unban (`/bans/mass-unban`), e.g. after a wave of false anti-cheat bans. Holds reason, filter and
 * status; the individual bans are in [BanMassRevokeItem]. **Never** deleted: it is the log. See
 * `docs/handbook/sanctions.md#mass-unban`.
 */
@Entity
@Table(indexes = [Index(columnList = "createdAt")])
data class BanMassRevoke(
    /** Who triggered it; `User`, not `WebUser`, like the other action histories. */
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    /** Mandatory reason (≥ 10 characters). Every ban gets `mass-unban.revoke-reason` ("Mass unban #<id>: <reason>") in the system language. */
    @Column(length = Length.LONG32)
    var reason: String = "",
    /** Stored filter, for stragglers: bans arriving later that match the same way. */
    var filterFrom: LocalDateTime = utcNow(),
    var filterTo: LocalDateTime = utcNow(),
    /** `BanSource` names, comma-separated. */
    var filterSources: String = "",
    /** Detections (first line of the AC reason), one per line. Empty = all. */
    @Column(length = Length.LONG32)
    var filterDetections: String = "",
    /** Notify players via a private thread in the sanctions channel (only on the instance sending to Discord). */
    var notifyPlayers: Boolean = false,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: BanMassRevokeStatus = BanMassRevokeStatus.RUNNING,
    var finishedAt: LocalDateTime? = null,
    /** Summary post and player messages are out (once per action, not again for stragglers). */
    var announced: Boolean = false,
    @ManyToOne
    var undoneBy: User? = null,
    var undoneAt: LocalDateTime? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BanMassRevoke) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "BanMassRevoke(id=$id, status=$status)"
}

/**
 * One panel ban within a [BanMassRevoke]. Ban evasion copies get their own row ([evasionCopy] = true,
 * status `NO_ID`). The WaveShield result is also stored on the ban itself (`UserBan.antiCheatUnbanStatus`)
 * so the user file shows it without this table.
 */
@Entity
@Table(indexes = [Index(columnList = "action_id")])
data class BanMassRevokeItem(
    @ManyToOne
    var action: BanMassRevoke? = null,
    @ManyToOne
    var ban: UserBan? = null,
    var antiCheatId: String? = null,
    var evasionCopy: Boolean = false,
    /** Panel ban lifted. */
    var panelDone: Boolean = false,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var wsStatus: AntiCheatUnbanStatus = AntiCheatUnbanStatus.PENDING,
    @Column(length = Length.LONG32)
    var wsError: String? = null,
    var attempts: Int = 0,
    /** Added as a straggler (after the first run). */
    var straggler: Boolean = false,
    /** Set active again by "undo". */
    var undone: Boolean = false,
    /** The player got (or was attempted to get) the "ban lifted" message. */
    var notified: Boolean = false,
    /**
     * **Deselected** in the preview: stays active, only listed in the log. Without this row the ban would
     * wrongly show up again as a straggler on the detail page.
     */
    var skipped: Boolean = false,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BanMassRevokeItem) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "BanMassRevokeItem(id=$id, antiCheatId=$antiCheatId, wsStatus=$wsStatus)"
}
