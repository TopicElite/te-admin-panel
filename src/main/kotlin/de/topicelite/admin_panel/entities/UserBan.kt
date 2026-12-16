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
    // Verweis auf Original-Ban bei Ban-Evasion (kopierter Ban)
    @ManyToOne
    var copiedFromBan: UserBan? = null,
    // Security-Ban (automatischer Ban durch Security-Check)
    var securityBan: Boolean = false,
    /**
     * Ergebnis des Entbannens bei WaveShield (seit 1.86). `null` = nie entbannt oder vor 1.86
     * entbannt. `FAILED` heißt: im Panel aufgehoben, bei WaveShield **weiter gebannt** — die Akte
     * zeigt das mit „Erneut senden“.
     */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var antiCheatUnbanStatus: AntiCheatUnbanStatus? = null,
    @Column(length = Length.LONG32)
    var antiCheatUnbanError: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
