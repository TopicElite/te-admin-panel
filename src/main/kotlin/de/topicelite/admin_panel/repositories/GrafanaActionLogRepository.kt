package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.GrafanaActionLog
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface GrafanaActionLogRepository : JpaRepository<GrafanaActionLog, Long> {
    fun findTop20ByDiscordIdLongOrderByCreatedAtDescIdDesc(discordIdLong: Long): List<GrafanaActionLog>
    fun findTop30ByLogGroupIdOrderByCreatedAtDescIdDesc(logGroupId: Long): List<GrafanaActionLog>
}
