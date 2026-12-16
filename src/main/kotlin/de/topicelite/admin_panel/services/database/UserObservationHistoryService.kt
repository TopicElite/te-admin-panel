package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserObservationHistory
import de.topicelite.admin_panel.repositories.UserObservationHistoryRepository
import org.springframework.stereotype.Service

@Service
class UserObservationHistoryService(
    private val repo: UserObservationHistoryRepository,
    private val notificationService: NotificationService
) {
    fun save(history: UserObservationHistory) = repo.save(history)
    fun getAllByAffectedUser(user: User) = repo.findByAffectedUserOrderByTimeStampDesc(user)
    fun getAllByAffectedUserAndAnalyzeObservation(user: User, analyzeObservation: Boolean) =
        repo.findByAffectedUserAndAnalyzeObservationOrderByTimeStampDesc(user, analyzeObservation)
    fun createHistory(history: UserObservationHistory): UserObservationHistory {
        val saved = repo.save(history)
        notificationService.sendUserObservationStarted(history)
        return saved
    }
}
