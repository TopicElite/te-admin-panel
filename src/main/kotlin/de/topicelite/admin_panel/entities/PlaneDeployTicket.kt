package de.topicelite.admin_panel.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Plane-Ticket, das an mindestens einer Deploy-Anfrage hängt.
 *
 * [lastState] ist der Status, den das Panel zuletzt gesetzt hat. Steht das Ticket in Plane auf einem
 * anderen Status, hat ihn jemand von Hand geändert, und das Panel lässt ihn stehen.
 */
@Entity
data class PlaneDeployTicket(
    @Column(unique = true, length = 40)
    var ticketKey: String = "",
    var projectId: String = "",
    var issueId: String = "",
    var lastState: String? = null,
    var lastStateAt: LocalDateTime? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
