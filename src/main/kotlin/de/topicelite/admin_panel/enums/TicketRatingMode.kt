package de.topicelite.admin_panel.enums

/** Whether and to whom the rating of a closed ticket is credited, per ticket category. */
enum class TicketRatingMode(val displayName: String) {
    /** No rating request, no automatic claiming. */
    OFF("Aus"),
    /** The rating counts for the team member the ticket is assigned to when closed. */
    PERSONAL("Persönlich (Bearbeiter)"),
    /** The rating counts for the category as a whole and enters no personal average. */
    TEAM("Team (ohne Person)"),
}
