package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.TicketCategory
import org.springframework.data.jpa.repository.JpaRepository

interface TicketCategoryRepository : JpaRepository<TicketCategory, Long> {
    fun findAllByOrderBySortOrderAsc(): List<TicketCategory>
}
