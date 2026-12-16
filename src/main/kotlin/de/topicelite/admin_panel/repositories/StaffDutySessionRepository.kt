package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.StaffDutySession
import de.topicelite.admin_panel.entities.WebUser
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime
import java.util.Optional

interface StaffDutySessionRepository : JpaRepository<StaffDutySession, Long> {
    fun findByWebUserAndEndedAtIsNull(webUser: WebUser): Optional<StaffDutySession>
    fun findByWebUserAndStartedAtBetween(webUser: WebUser, from: LocalDateTime, to: LocalDateTime): List<StaffDutySession>
    fun findByEndedAtIsNull(): List<StaffDutySession>
}
