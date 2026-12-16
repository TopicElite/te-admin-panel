package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToOne
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
data class UserWarn(
    @ManyToOne
    var affectedUser: User? = null,
    @ManyToOne
    var fromUser: User? = null,
    @Column(length = Length.LONG32)
    var reason: String = "",
    var verbal: Boolean = false,
    var timeStamp: LocalDateTime = utcNow(),
    var revoked: Boolean = false,
    var revokedDateTime: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var revokedReason: String? = "",
    var txAdminId: String = "",
    @ManyToOne
    var revokedBy: User? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
