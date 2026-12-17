package de.topicelite.admin_panel.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Plane ticket attached to at least one deploy request.
 *
 * [lastState] is the state the panel set last. If the ticket has a different state in Plane, someone
 * changed it by hand, and the panel leaves it.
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
