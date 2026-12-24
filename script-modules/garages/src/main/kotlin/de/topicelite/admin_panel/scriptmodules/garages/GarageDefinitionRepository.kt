package de.topicelite.admin_panel.scriptmodules.garages

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface GarageDefinitionRepository : JpaRepository<GarageDefinition, Long> {
    fun findByGarageKey(garageKey: String): GarageDefinition?
}
