package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.FiveMApiEvent
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

interface FiveMApiEventRepository : JpaRepository<FiveMApiEvent, String> {

    fun deleteByReceivedAtBefore(cutoff: LocalDateTime): Long
}
