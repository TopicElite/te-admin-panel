package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ConfigQueueRanking
import org.springframework.data.jpa.repository.JpaRepository

interface ConfigQueueRankingRepository : JpaRepository<ConfigQueueRanking, Long> {
    fun existsByDiscordRoleId(discordRoleId: Long): Boolean
    fun existsByDiscordRoleIdAndIdNot(discordRoleId: Long, id: Long): Boolean
}
