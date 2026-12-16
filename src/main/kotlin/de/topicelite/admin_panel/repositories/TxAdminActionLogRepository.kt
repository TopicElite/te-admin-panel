package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.TxAdminActionLog
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface TxAdminActionLogRepository : JpaRepository<TxAdminActionLog, Long> {
    /** Panel-Protokoll auf der txAdmin-Seite — neueste zuerst. `createdBy` ist `@ManyToOne` (eager). */
    fun findTop200ByServerIdOrderByCreatedAtDesc(serverId: Long): List<TxAdminActionLog>
}
