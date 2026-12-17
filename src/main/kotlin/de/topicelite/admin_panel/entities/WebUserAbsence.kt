package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/** Absence as a **time range**. The orphaned column `date` stays nullable in the DB. */
@Entity
data class WebUserAbsence(
    @ManyToOne var webUser: WebUser = WebUser(),
    var startAt: LocalDateTime = utcNow(),
    var endAt: LocalDateTime = utcNow(),
    // All-day switch from the modal.
    var allDay: Boolean = false,
    @Column(length = Length.LONG32) var reason: String = "",
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
