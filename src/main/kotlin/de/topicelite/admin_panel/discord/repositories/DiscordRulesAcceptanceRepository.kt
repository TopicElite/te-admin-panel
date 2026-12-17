package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordRulesAcceptance
import org.springframework.data.jpa.repository.JpaRepository

interface DiscordRulesAcceptanceRepository : JpaRepository<DiscordRulesAcceptance, Long> {

    fun findByDiscordId(discordId: Long): DiscordRulesAcceptance?

    /** For the verification page: the latest confirmations. */
    fun findTop10ByOrderByAcceptedAtDesc(): List<DiscordRulesAcceptance>
}
