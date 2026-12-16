package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.CheaterStatsThreshold
import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import org.springframework.data.jpa.repository.JpaRepository

/**
 * Die Schwellen je Endpunkt und Folge.
 *
 * Gelesen werden sie fast immer ueber `CheaterStatsEndpointPolicy.thresholds` (EAGER) — dieses
 * Repository braucht es nur, um einzelne Zeilen gezielt zu speichern, ohne die ganze Policy
 * durch den Cascade zu schicken.
 */
interface CheaterStatsThresholdRepository : JpaRepository<CheaterStatsThreshold, Long> {

    fun findByPolicyAndStage(
        policy: CheaterStatsEndpointPolicy,
        stage: CheaterStatsActionStage,
    ): CheaterStatsThreshold?
}
