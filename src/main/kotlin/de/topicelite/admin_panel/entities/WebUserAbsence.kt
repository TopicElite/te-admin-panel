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

/**
 * Abwesenheit als **Zeitraum** (früher: eine Zeile pro Tag mit `date: LocalDate`). Die Alt-Spalte
 * `date` bleibt nach der Migration verwaist in der DB stehen — sie wurde dabei nullable gemacht
 * (Marker `2026-07-24-absence-range`), denn `ddl-auto=update` droppt nie.
 */
@Entity
data class WebUserAbsence(
    @ManyToOne var webUser: WebUser = WebUser(),
    var startAt: LocalDateTime = utcNow(),
    var endAt: LocalDateTime = utcNow(),
    // Ganztägig-Schalter aus dem Modal. SQL-Default, damit Bestandszeilen nach dem Spalten-Add
    // nicht NULL sind (der Backfill setzt migrierte Alt-Einträge zusätzlich auf true).
    var allDay: Boolean = false,
    @Column(length = Length.LONG32) var reason: String = "",
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
