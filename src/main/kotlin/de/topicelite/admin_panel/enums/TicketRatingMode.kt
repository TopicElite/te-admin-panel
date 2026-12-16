package de.topicelite.admin_panel.enums

/** Ob und wem die Bewertung eines geschlossenen Tickets angerechnet wird — je Ticket-Kategorie. */
enum class TicketRatingMode(val displayName: String) {
    /** Keine Bewertungsanfrage, kein automatisches Claimen. */
    OFF("Aus"),
    /** Die Bewertung zählt für den Teamler, dem das Ticket beim Schließen zugewiesen ist. */
    PERSONAL("Persönlich (Bearbeiter)"),
    /** Die Bewertung zählt für die Kategorie als Ganzes und geht in keinen persönlichen Durchschnitt ein. */
    TEAM("Team (ohne Person)"),
}
