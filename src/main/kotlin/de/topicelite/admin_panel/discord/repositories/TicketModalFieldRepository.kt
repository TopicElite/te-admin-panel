package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.TicketModalField
import org.springframework.data.jpa.repository.JpaRepository

interface TicketModalFieldRepository : JpaRepository<TicketModalField, Long>
