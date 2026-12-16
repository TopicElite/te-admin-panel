package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserObservationHistory
import org.springframework.data.repository.CrudRepository

interface UserObservationHistoryRepository : CrudRepository<UserObservationHistory, Long> {
    fun findByAffectedUserOrderByTimeStampDesc(affectedUser: User): List<UserObservationHistory>
    fun findByAffectedUserAndAnalyzeObservationOrderByTimeStampDesc(affectedUser: User, analyzeObservation: Boolean): List<UserObservationHistory>
}
