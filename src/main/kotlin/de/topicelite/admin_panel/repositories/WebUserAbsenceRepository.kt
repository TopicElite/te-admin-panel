package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserAbsence
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

interface WebUserAbsenceRepository : JpaRepository<WebUserAbsence, Long> {
    fun findByWebUserOrderByStartAtAsc(webUser: WebUser): List<WebUserAbsence>

    // Overlap: all entries that intersect the visible range (start <= rangeEnd AND end >= rangeStart)
    fun findByStartAtLessThanEqualAndEndAtGreaterThanEqual(
        rangeEnd: LocalDateTime,
        rangeStart: LocalDateTime,
    ): List<WebUserAbsence>
}
