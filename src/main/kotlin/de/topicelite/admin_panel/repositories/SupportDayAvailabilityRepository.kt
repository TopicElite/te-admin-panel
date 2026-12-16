package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SupportDayAvailability
import de.topicelite.admin_panel.entities.SupportWeeklyRecord
import org.springframework.data.repository.CrudRepository

interface SupportDayAvailabilityRepository : CrudRepository<SupportDayAvailability, Long> {

    fun findByWeeklyRecord(record: SupportWeeklyRecord): List<SupportDayAvailability>

}
