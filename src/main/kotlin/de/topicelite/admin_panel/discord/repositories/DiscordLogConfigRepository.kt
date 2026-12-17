package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordLogConfig
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface DiscordLogConfigRepository : JpaRepository<DiscordLogConfig, Long> {

    /** Singleton row (oldest first); the service does findOrCreate. */
    @Query("SELECT c FROM DiscordLogConfig c ORDER BY c.id ASC LIMIT 1")
    fun findFirst(): DiscordLogConfig?
}
