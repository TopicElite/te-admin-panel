package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ImmigrationDutySession
import de.topicelite.admin_panel.entities.WebUser
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime
import java.util.Optional

interface ImmigrationDutySessionRepository : JpaRepository<ImmigrationDutySession, Long> {
    fun findByWebUserAndEndedAtIsNull(webUser: WebUser): Optional<ImmigrationDutySession>
    fun findByWebUserAndStartedAtBetween(webUser: WebUser, from: LocalDateTime, to: LocalDateTime): List<ImmigrationDutySession>
    fun findByEndedAtIsNull(): List<ImmigrationDutySession>
}
