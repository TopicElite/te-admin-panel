package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.CheaterStatsThreshold
import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import org.springframework.data.jpa.repository.JpaRepository

/**
 * The thresholds per endpoint and consequence.
 *
 * Almost always read through `CheaterStatsEndpointPolicy.thresholds` (EAGER); this repository only saves
 * single rows without sending the whole policy through the cascade.
 */
interface CheaterStatsThresholdRepository : JpaRepository<CheaterStatsThreshold, Long> {

    fun findByPolicyAndStage(
        policy: CheaterStatsEndpointPolicy,
        stage: CheaterStatsActionStage,
    ): CheaterStatsThreshold?
}
