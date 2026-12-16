package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
@Table(name = "user_temp_ban")
data class UserTempBan(
    @ManyToOne
    var affectedUser: User? = null,
    @ManyToOne
    var fromUser: User? = null,
    @Column(length = Length.LONG32)
    var reason: String? = "",
    var endTimeStamp: LocalDateTime = utcNow().plusMinutes(10),
    var timeStamp: LocalDateTime = utcNow(),
    var revoked: Boolean = false,
    var revokedDateTime: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var revokedReason: String? = "",
    var txAdminId: String? = "",
    @ManyToOne
    var revokedBy: User? = null,
    // Verweis auf Original-Ban bei Ban-Evasion (kopierter Ban)
    @ManyToOne
    var copiedFromBan: UserTempBan? = null,
    /** Ban id at the anti-cheat (WaveShield), set by the file import; lifting the ban sends the unban there. */
    var antiCheatId: String? = null,
    /** Result of that unban, as at `UserBan`; `null` = never sent (no id, or not lifted). */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var antiCheatUnbanStatus: AntiCheatUnbanStatus? = null,
    @Column(length = Length.LONG32)
    var antiCheatUnbanError: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    /** Ran out on its own (not lifted): shown as expired, nothing left to lift. Not a column (no backing field). */
    val expired: Boolean
        get() = !revoked && endTimeStamp.isBefore(utcNow())
}