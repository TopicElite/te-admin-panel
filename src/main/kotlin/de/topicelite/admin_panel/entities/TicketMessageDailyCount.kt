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
 * Ticket-Nachrichten je Teammitglied und **Tag** — eine Zeile pro (WebUser, Datum) mit Zähler.
 *
 * Bewusst nur tagesgenau: Wochen und Kalendermonate brechen immer auf Tagesgrenzen, für deren
 * exakte Auswertung ist der Tageszähler also **genauso präzise** wie ein Log je Einzelnachricht —
 * speichert aber keine Uhrzeiten und damit deutlich weniger Detail über einzelne Personen.
 *
 * Vorgänger `TicketMessageLog` (eine Zeile je Nachricht mit Zeitstempel) wurde in v1.39.1 durch
 * diese Tabelle ersetzt.
 */
@Entity
@Table(uniqueConstraints = [UniqueConstraint(columnNames = ["web_user_id", "date"])])
data class TicketMessageDailyCount(
    @ManyToOne var webUser: WebUser = WebUser(),
    var date: LocalDate = SystemTime.today(),
    var messageCount: Int = 0,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
