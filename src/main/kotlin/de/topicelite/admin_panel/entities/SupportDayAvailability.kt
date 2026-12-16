package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.SystemTime
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import java.time.LocalDate
import jakarta.persistence.GenerationType

@Entity
data class SupportDayAvailability(
    @ManyToOne var weeklyRecord: SupportWeeklyRecord = SupportWeeklyRecord(),
    var date: LocalDate = SystemTime.today(),
    var available: Boolean = true,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
