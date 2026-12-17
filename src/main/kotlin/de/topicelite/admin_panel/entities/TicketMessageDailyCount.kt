package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.SystemTime
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.LocalDate
import jakarta.persistence.GenerationType

/**
 * Ticket messages per team member and **day**: one row per (WebUser, date) with a counter.
 *
 * Deliberately per day only: weeks and calendar months always break on day boundaries, so the daily
 * counter is **as precise** as a log per message, but stores no times and thus far less detail about
 * individuals.
 */
@Entity
@Table(uniqueConstraints = [UniqueConstraint(columnNames = ["web_user_id", "date"])])
data class TicketMessageDailyCount(
    @ManyToOne var webUser: WebUser = WebUser(),
    var date: LocalDate = SystemTime.today(),
    var messageCount: Int = 0,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
