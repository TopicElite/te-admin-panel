package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.TicketSystemConfig
import org.springframework.data.jpa.repository.JpaRepository

interface TicketSystemConfigRepository : JpaRepository<TicketSystemConfig, Long>
