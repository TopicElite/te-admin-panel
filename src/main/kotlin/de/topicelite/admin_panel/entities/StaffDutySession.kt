package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * A session in the **duty mode** of te_staff (admin menu). Not to be confused with the immigration duty
 * (immigration script via te_bridge), stored in [ImmigrationDutySession].
 */
@Entity
data class StaffDutySession(
    @ManyToOne var webUser: WebUser = WebUser(),
    var startedAt: LocalDateTime = utcNow(),
    var endedAt: LocalDateTime? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
