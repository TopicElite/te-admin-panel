package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.PlaneTicketLink
import de.topicelite.admin_panel.entities.PlaneTicketReply
import org.springframework.data.jpa.repository.JpaRepository

interface PlaneTicketLinkRepository : JpaRepository<PlaneTicketLink, Long> {
    fun findByTicketId(ticketId: Long): PlaneTicketLink?
    fun existsByTicketIdAndResolvedAtIsNull(ticketId: Long): Boolean
    fun findAllByPlaneIssueIdAndResolvedAtIsNull(planeIssueId: String): List<PlaneTicketLink>
    fun countByPlaneIssueIdAndResolvedAtIsNull(planeIssueId: String): Long
}

interface PlaneTicketReplyRepository : JpaRepository<PlaneTicketReply, Long> {
    fun findAllByLinkIdOrderByCreatedAtAsc(linkId: Long): List<PlaneTicketReply>
}
