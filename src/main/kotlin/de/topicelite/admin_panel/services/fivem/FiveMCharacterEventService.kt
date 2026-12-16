package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.FiveMCharacterEvent
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.enums.FiveMCharacterEventType
import de.topicelite.admin_panel.models.ActivityFiveMItem
import de.topicelite.admin_panel.repositories.FiveMCharacterEventRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
@Transactional
class FiveMCharacterEventService(
    private val characterEventRepository: FiveMCharacterEventRepository,
    private val eventPublisher: ApplicationEventPublisher
) {

    fun save(event: FiveMCharacterEvent): FiveMCharacterEvent {
        return characterEventRepository.save(event)
    }

    fun getByFiveMUser(fiveMUser: FiveMUser): MutableList<FiveMCharacterEvent> {
        return characterEventRepository.findByFiveMUserOrderByTimestampDesc(fiveMUser)
    }

    fun getByCharId(charId: Int): MutableList<FiveMCharacterEvent> {
        return characterEventRepository.findByCharIdOrderByTimestampDesc(charId)
    }

    fun getByTimestampAfter(timestamp: LocalDateTime): MutableList<FiveMCharacterEvent> {
        return characterEventRepository.findByTimestampAfter(timestamp)
    }

    /** `live = false`: nachgeliefertes Ereignis aus der Warteschlange von te_bridge — kein SSE-Push. */
    fun logCharacterJoin(fiveMUser: FiveMUser, charId: Int, playerName: String, playerId: String, timestamp: LocalDateTime = utcNow(), live: Boolean = true): FiveMCharacterEvent {
        val event = FiveMCharacterEvent(
            fiveMUser = fiveMUser,
            charId = charId,
            eventType = FiveMCharacterEventType.JOIN,
            timestamp = timestamp,
            playerName = playerName,
            playerId = playerId
        )
        val saved = characterEventRepository.save(event)
        if (live) eventPublisher.publishEvent(ActivityFiveMItem.fromFiveMCharacterEvent(saved))
        return saved
    }

    fun logCharacterLeave(fiveMUser: FiveMUser, charId: Int, playerName: String, playerId: String, timestamp: LocalDateTime = utcNow(), live: Boolean = true): FiveMCharacterEvent {
        val event = FiveMCharacterEvent(
            fiveMUser = fiveMUser,
            charId = charId,
            eventType = FiveMCharacterEventType.LEAVE,
            timestamp = timestamp,
            playerName = playerName,
            playerId = playerId,
        )
        val saved = characterEventRepository.save(event)
        if (live) eventPublisher.publishEvent(ActivityFiveMItem.fromFiveMCharacterEvent(saved))
        return saved
    }
}
