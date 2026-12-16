package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.entities.TicketModalResponse
import org.springframework.data.jpa.repository.JpaRepository

interface TicketModalResponseRepository : JpaRepository<TicketModalResponse, Long> {
    fun findByTicketOrderBySortOrderAsc(ticket: Ticket): List<TicketModalResponse>
}
