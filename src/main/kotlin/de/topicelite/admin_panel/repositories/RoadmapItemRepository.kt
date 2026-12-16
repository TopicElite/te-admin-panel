package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.RoadmapItem
import org.springframework.data.jpa.repository.JpaRepository

interface RoadmapItemRepository : JpaRepository<RoadmapItem, Long> {
    fun findByTicketKey(ticketKey: String): RoadmapItem?
    fun findByPlaneIssueId(planeIssueId: String): RoadmapItem?
    fun findByTicketKeyIn(keys: Collection<String>): List<RoadmapItem>
}
