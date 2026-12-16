package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ImmigrationLog
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import org.springframework.data.repository.CrudRepository
import java.time.LocalDateTime

interface ImmigrationLogRepository : CrudRepository<ImmigrationLog, Long> {

    fun findTop50ByOrderByTimestampDesc(): List<ImmigrationLog>
    fun findByTargetUserOrderByTimestampDesc(targetUser: User): List<ImmigrationLog>
    fun findByPerformedByOrderByTimestampDesc(performedBy: WebUser): List<ImmigrationLog>

    /** Wie viele Spieler ein Supporter im Zeitraum eingereist hat (Support-Uebersicht). */
    fun countByPerformedByAndTimestampBetween(
        performedBy: WebUser,
        from: LocalDateTime,
        to: LocalDateTime,
    ): Int

}
