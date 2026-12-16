package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.PendingRemoval
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface PendingRemovalRepository : JpaRepository<PendingRemoval, Long> {
    fun findAllByScopeInAndPublishState(scopes: Collection<RemovalScope>, publishState: PublishState): List<PendingRemoval>
    fun findAllByScopeAndEntryKey(scope: RemovalScope, entryKey: String): List<PendingRemoval>
}
