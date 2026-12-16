package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ChangelogEntry
import de.topicelite.admin_panel.enums.ChangelogEntryStatus
import de.topicelite.admin_panel.enums.ChangelogVisibility
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface ChangelogEntryRepository : JpaRepository<ChangelogEntry, Long> {
    fun findByDeployRequestId(deployRequestId: Long): List<ChangelogEntry>
    fun findByStatusOrderByIdAsc(status: ChangelogEntryStatus): List<ChangelogEntry>
    fun countByStatus(status: ChangelogEntryStatus): Long
    fun findByVisibilityOrderByIdDesc(visibility: ChangelogVisibility): List<ChangelogEntry>

    @Query("select distinct e.deployRequestId from ChangelogEntry e where e.deployRequestId is not null")
    fun findLinkedRequestIds(): List<Long>
}
