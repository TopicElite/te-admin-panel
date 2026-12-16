package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordWelcomeConfig
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface DiscordWelcomeConfigRepository : JpaRepository<DiscordWelcomeConfig, Long> {

    /** Singleton-Zeile (älteste zuerst) — findOrCreate im Service. */
    @Query("SELECT c FROM DiscordWelcomeConfig c ORDER BY c.id ASC LIMIT 1")
    fun findFirst(): DiscordWelcomeConfig?
}
