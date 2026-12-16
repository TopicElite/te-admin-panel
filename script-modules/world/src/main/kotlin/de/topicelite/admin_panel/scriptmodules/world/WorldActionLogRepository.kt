package de.topicelite.admin_panel.scriptmodules.world

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface WorldActionLogRepository : JpaRepository<WorldActionLog, Long> {
    fun findTop20ByActionOrderByCreatedAtDescIdDesc(action: String): List<WorldActionLog>
}
