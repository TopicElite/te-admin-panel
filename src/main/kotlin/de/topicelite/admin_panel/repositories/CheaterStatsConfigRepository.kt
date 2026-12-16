package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsConfig
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface CheaterStatsConfigRepository : JpaRepository<CheaterStatsConfig, Long> {

    @Query("SELECT c FROM CheaterStatsConfig c ORDER BY c.id ASC LIMIT 1")
    fun findFirst(): CheaterStatsConfig?
}
