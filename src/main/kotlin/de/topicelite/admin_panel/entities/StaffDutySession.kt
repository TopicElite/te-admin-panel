package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Eine Session im **Duty-Modus** von te_staff (Admin-Menü). Nicht zu verwechseln mit dem
 * Einreise-Dienst (Einreise-Skript über te_bridge), der in [ImmigrationDutySession] steht.
 */
@Entity
data class StaffDutySession(
    @ManyToOne var webUser: WebUser = WebUser(),
    var startedAt: LocalDateTime = utcNow(),
    var endedAt: LocalDateTime? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
