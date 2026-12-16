package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.QuickLink
import org.springframework.data.jpa.repository.JpaRepository

interface QuickLinkRepository : JpaRepository<QuickLink, Long> {
    fun findAllByOrderBySortOrderAscLabelAsc(): List<QuickLink>
}
