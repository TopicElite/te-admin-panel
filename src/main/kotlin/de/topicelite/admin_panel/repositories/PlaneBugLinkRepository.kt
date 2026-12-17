package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.PlaneBugLink
import org.springframework.data.jpa.repository.JpaRepository

interface PlaneBugLinkRepository : JpaRepository<PlaneBugLink, Long> {

    /** Plane → Discord: which thread belongs to this work item? */
    fun findByPlaneIssueId(planeIssueId: String): PlaneBugLink?

    /** Discord → Plane: which work item belongs to this thread? */
    fun findByDiscordThreadIdLong(discordThreadIdLong: Long): PlaneBugLink?
}
