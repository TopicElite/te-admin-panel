package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SupportMove
import de.topicelite.admin_panel.entities.WebUser
import org.springframework.data.repository.CrudRepository
import java.time.LocalDateTime

interface SupportMoveRepository : CrudRepository<SupportMove, Long> {

    fun findByWebUserAndTimestampBetweenOrderByTimestampDesc(
        webUser: WebUser,
        from: LocalDateTime,
        to: LocalDateTime
    ): List<SupportMove>

    fun countByWebUserAndTimestampBetween(
        webUser: WebUser,
        from: LocalDateTime,
        to: LocalDateTime
    ): Int

}
