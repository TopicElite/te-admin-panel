package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserAbsence
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

interface WebUserAbsenceRepository : JpaRepository<WebUserAbsence, Long> {
    fun findByWebUserOrderByStartAtAsc(webUser: WebUser): List<WebUserAbsence>

    // Overlap-Query: alle Einträge, die den sichtbaren Zeitfenster-Bereich schneiden
    // (start <= rangeEnd UND end >= rangeStart). Für Kalender-Feed + per-Tag-Expansion.
    fun findByStartAtLessThanEqualAndEndAtGreaterThanEqual(
        rangeEnd: LocalDateTime,
        rangeStart: LocalDateTime,
    ): List<WebUserAbsence>
}
