package de.topicelite.admin_panel.models

/**
 * FullCalendar-Event für die Abwesenheits-Kalender-Ansicht. `start`/`end` als ISO-DateTime-Strings,
 * `allDay` steuert das Rendering (ganztägiger Balken vs. Zeit-Event). `own` markiert eigene Einträge
 * (nur diese sind im Frontend editier-/löschbar); `reason` landet in `extendedProps`. Die Einfärbung
 * passiert im Frontend über CSS-Klassen (`absence-own`/`absence-other`), damit die Theme-Tokens die
 * Farben bestimmen — kein serverseitiges Hex.
 */
data class AbsenceEventDto(
    val id: Long,
    val title: String,
    val start: String,
    val end: String,
    val allDay: Boolean,
    val reason: String,
    val own: Boolean,
)
