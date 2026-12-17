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
     * All JOIN/LEAVE events of several FiveM users in a time window, **one** query for the whole team
     * (no N+1). Basis of the exact IC hours.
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