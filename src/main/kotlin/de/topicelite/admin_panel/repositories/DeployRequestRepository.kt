package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.enums.DeployRequestStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface DeployRequestRepository : JpaRepository<DeployRequest, Long> {
    fun findByStatusOrderByCreatedAtDesc(status: DeployRequestStatus): List<DeployRequest>
    fun findAllByOrderByCreatedAtDesc(): List<DeployRequest>
    fun countByStatus(status: DeployRequestStatus): Long
    fun findByStatusInOrderByCategoryAscChangeTypeAsc(statuses: List<DeployRequestStatus>): List<DeployRequest>

    // Persönliche API-Tokens (/api/v1/deploy-requests): nur eigene Anfragen
    fun findTop50ByCreatedBy_IdOrderByCreatedAtDesc(createdById: Long): List<DeployRequest>
    fun findTop50ByCreatedBy_IdAndStatusOrderByCreatedAtDesc(createdById: Long, status: DeployRequestStatus): List<DeployRequest>
    fun countByCreatedBy_IdAndStatusAndCreatedViaTokenIdIsNotNull(createdById: Long, status: DeployRequestStatus): Long

    @Query("select distinct r from DeployRequest r join r.planeTickets t where t = :ticketKey")
    fun findByPlaneTicket(@Param("ticketKey") ticketKey: String): List<DeployRequest>

    @Query(
        "select distinct r from DeployRequest r join r.planeTickets t " +
            "where r.status in :statuses and r.liveAt is null and r.deployedAt is not null"
    )
    fun findWaitingForRestart(@Param("statuses") statuses: Collection<DeployRequestStatus>): List<DeployRequest>
}
