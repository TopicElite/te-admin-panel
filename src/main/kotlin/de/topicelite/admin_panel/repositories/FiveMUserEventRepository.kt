package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.FiveMUserEvent
import de.topicelite.admin_panel.enums.FiveMUserEventType
import org.springframework.data.repository.CrudRepository
import java.time.LocalDateTime
import java.util.Optional

interface FiveMUserEventRepository: CrudRepository<FiveMUserEvent, Long> {

    fun findByTimestampAfter(timestamp: LocalDateTime): MutableList<FiveMUserEvent>

    /**
     * Alle JOIN/LEAVE-Events mehrerer FiveM-User in einem Zeitfenster — **eine** Query für den
     * ganzen Team-Bestand (kein N+1). Basis der exakten IC-Stunden-Berechnung.
     */
    fun findByFiveMUserInAndTimestampBetweenOrderByTimestampAsc(
        fiveMUsers: List<FiveMUser>,
        from: LocalDateTime,
        to: LocalDateTime
    ): List<FiveMUserEvent>

    fun findTopByFiveMUserAndEventTypeOrderByTimestampDesc(
        fiveMUser: FiveMUser,
        eventType: FiveMUserEventType
    ): Optional<FiveMUserEvent>

    fun findTopByFiveMUserAndEventTypeAndTimestampBeforeOrderByTimestampDesc(
        fiveMUser: FiveMUser,
        eventType: FiveMUserEventType,
        before: LocalDateTime
    ): Optional<FiveMUserEvent>

}