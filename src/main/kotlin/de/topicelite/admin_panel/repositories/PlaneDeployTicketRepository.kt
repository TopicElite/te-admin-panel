package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.PlaneDeployTicket
import org.springframework.data.jpa.repository.JpaRepository

interface PlaneDeployTicketRepository : JpaRepository<PlaneDeployTicket, Long> {
    fun findByTicketKey(ticketKey: String): PlaneDeployTicket?
    fun findByLastStateIn(states: Collection<String>): List<PlaneDeployTicket>
}
