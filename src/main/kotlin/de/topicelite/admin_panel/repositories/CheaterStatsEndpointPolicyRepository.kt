package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import org.springframework.data.jpa.repository.JpaRepository

interface CheaterStatsEndpointPolicyRepository : JpaRepository<CheaterStatsEndpointPolicy, Long> {

    fun findByEndpoint(endpoint: CheaterStatsEndpoint): CheaterStatsEndpointPolicy?
}
