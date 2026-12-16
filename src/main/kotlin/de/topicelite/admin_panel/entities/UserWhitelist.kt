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
data class UserWhitelist(
    @ManyToOne
    var affectedUser: User = User(),
    @ManyToOne
    var fromUser: User = User(),
    var timeStamp: LocalDateTime = utcNow(),
    var revoked: Boolean = false,
    var revokedDateTime: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var revokedReason: String = "",
    @ManyToOne
    var revokedBy: User? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null

//    var askForApproval: Boolean = false,
//    var rejectReason: String = "",
//    @ManyToOne
//    var approvalUser: User? = null,
)