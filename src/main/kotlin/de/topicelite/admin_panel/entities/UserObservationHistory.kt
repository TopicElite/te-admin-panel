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

@Entity
data class UserObservationHistory(
    @ManyToOne var affectedUser: User = User(),
    @ManyToOne var fromUser: User = User(),
    var analyzeObservation: Boolean = false,
    var activated: Boolean = true,
    @Column(length = Length.LONG32) var reason: String = "",
    var timeStamp: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
