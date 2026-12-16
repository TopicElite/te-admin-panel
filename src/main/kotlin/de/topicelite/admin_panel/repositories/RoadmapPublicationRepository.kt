package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.RoadmapPublication
import org.springframework.data.jpa.repository.JpaRepository

interface RoadmapPublicationRepository : JpaRepository<RoadmapPublication, Long> {
    fun findFirstByOrderByIdDesc(): RoadmapPublication?
}
