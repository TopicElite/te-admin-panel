package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordVerificationConfig
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface DiscordVerificationConfigRepository : JpaRepository<DiscordVerificationConfig, Long> {

    /** Singleton row (oldest first); the service does findOrCreate. */
    @Query("SELECT c FROM DiscordVerificationConfig c ORDER BY c.id ASC LIMIT 1")
    fun findFirst(): DiscordVerificationConfig?
}
