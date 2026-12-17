package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.TxAdminActionType
import de.topicelite.admin_panel.gameserver.GameServer
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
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
 * A txAdmin action triggered via the panel (server control, restart schedule, resource, console command).
 * txAdmin itself only logs the **panel account**; who was behind it is recorded only here.
 *
 * Written **on failure too** ([success] = false): a rejected stop attempt belongs in the log as much as a
 * successful one.
 */
@Entity
@Table(indexes = [Index(columnList = "server_id,createdAt")])
data class TxAdminActionLog(
    /** `null` once the server was deleted; [serverName] stays. */
    @ManyToOne(fetch = FetchType.LAZY)
    var server: GameServer? = null,
    @Column(length = 60)
    var serverName: String? = server?.name,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var action: TxAdminActionType = TxAdminActionType.SERVER_RESTART,
    /** Resource name, console command or time, depending on [action]. */
    @Column(length = Length.LONG32)
    var target: String? = null,
    var success: Boolean = false,
    /** Response from txAdmin or error message. */
    @Column(length = Length.LONG32)
    var message: String = "",
    /** Who triggered it: **`User`, not `WebUser`**, like the other action histories. */
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TxAdminActionLog) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "TxAdminActionLog(id=$id, server=$serverName, action=$action)"
}
