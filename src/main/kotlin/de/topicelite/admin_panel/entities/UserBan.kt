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
@Table(name = "user_ban")
data class UserBan(
    @ManyToOne
    var affectedUser: User? = null,
    @ManyToOne
    var fromUser: User? = null,
    @Column(length = Length.LONG32)
    var reason: String? = "",
    var timeStamp: LocalDateTime = utcNow(),
    var revoked: Boolean = false,
    var revokedDateTime: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var revokedReason: String? = "",
    var txAdminId: String? = "",
    var antiCheatId: String? = "",
    @ManyToOne
    var revokedBy: User? = null,
    // Original ban for ban evasion (copied ban)
    @ManyToOne
    var copiedFromBan: UserBan? = null,
    // Security ban (automatic ban by the security check)
    var securityBan: Boolean = false,
    /**
     * Result of the unban at WaveShield. `null` = never unbanned or unbanned before the status was tracked.
     * `FAILED` means lifted in the panel but **still banned** at WaveShield; the user file shows "resend".
     */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var antiCheatUnbanStatus: AntiCheatUnbanStatus? = null,
    @Column(length = Length.LONG32)
    var antiCheatUnbanError: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
