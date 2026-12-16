package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.FiveMCharacterEvent
import de.topicelite.admin_panel.entities.FiveMUser
import org.springframework.data.repository.CrudRepository
import java.time.LocalDateTime

interface FiveMCharacterEventRepository: CrudRepository<FiveMCharacterEvent, Long> {

    fun findByFiveMUserOrderByTimestampDesc(fiveMUser: FiveMUser): MutableList<FiveMCharacterEvent>

    fun findByCharIdOrderByTimestampDesc(charId: Int): MutableList<FiveMCharacterEvent>

    fun findByTimestampAfter(timestamp: LocalDateTime): MutableList<FiveMCharacterEvent>

}
