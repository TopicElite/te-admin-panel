package de.topicelite.admin_panel.models

/**
 * FullCalendar event for the absence calendar. `start`/`end` are ISO date-time strings, `allDay` drives
 * the rendering (all-day bar vs. timed event). `own` marks the viewer's entries (only those are editable
 * in the frontend); `reason` goes into `extendedProps`. Colouring happens in the frontend via CSS classes
 * (`absence-own`/`absence-other`) so the theme tokens decide the colours, no server-side hex.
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
