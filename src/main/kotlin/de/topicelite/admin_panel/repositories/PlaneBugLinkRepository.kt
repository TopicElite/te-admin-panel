package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.PlaneBugLink
import org.springframework.data.jpa.repository.JpaRepository

interface PlaneBugLinkRepository : JpaRepository<PlaneBugLink, Long> {

    /** Plane → Discord: welcher Thread gehoert zu diesem Arbeitselement? */
    fun findByPlaneIssueId(planeIssueId: String): PlaneBugLink?

    /** Discord → Plane: welches Arbeitselement gehoert zu diesem Thread? */
    fun findByDiscordThreadIdLong(discordThreadIdLong: Long): PlaneBugLink?
}
