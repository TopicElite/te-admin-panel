package de.topicelite.admin_panel.models

import de.topicelite.admin_panel.entities.WebUser
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Eine Zeile der Support-Aktivitäts-Übersicht — identisch aufgebaut für Wochen- und Monatsmodus,
 * da beide dieselben Zeitraum-Berechnungen nutzen.
 *
 * `availabilityMap`/`absenceMap` werden nur im Wochenmodus gefüllt (Tagespunkte Mo–So),
 * `absenceDayCount` nur im Monatsmodus (dort gibt es statt 28–31 Spalten eine Zahl).
 */
data class SupportActivityOverviewRow(
    val webUser: WebUser,
    val icHours: Double,
    val voiceSupportCount: Int,
    /** Ø Sterne der Voice-Supports im Zeitraum; `null` = keine Bewertung (oder kein Recht, sie zu sehen). */
    val ratingAverage: Double?,
    val ratingCount: Int,
    val ticketMessageCount: Int,
    /** false = aus Wochenwerten genähert (Zeitraum vor dem TicketMessageDailyCount) → UI zeigt `~` */
    val ticketMessagesExact: Boolean,
    /** Einreise-Dienst (Einreise-Skript, gemeldet über te_bridge). */
    val immigrationDutySeconds: Long,
    val immigrationDutyCount: Int,
    /** Duty-Modus von te_staff (Admin-Menü) — getrennt vom Einreise-Dienst. */
    val staffDutySeconds: Long,
    val staffDutyCount: Int,
    val immigrationCount: Int,
    val lastConnection: LocalDateTime?,
    /** Fertig formatiert (Monatsmodus: mehrere Wochenblöcke) — leer = keine Bemerkung. */
    val remarkText: String,
    val availabilityMap: Map<LocalDate, Boolean>,
    val absenceMap: Map<String, String?>,
    val absenceDayCount: Int,
)
