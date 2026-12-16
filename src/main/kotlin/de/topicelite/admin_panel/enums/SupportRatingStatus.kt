package de.topicelite.admin_panel.enums

/** Zustand einer Bewertungsanfrage nach einem Voice-Support. */
enum class SupportRatingStatus {
    /** Thread erstellt, noch keine Sterne vergeben. */
    OPEN,
    /** Sterne vergeben — zählt in Listen und Durchschnitt. */
    RATED,
    /** Spieler hat „Nicht bewerten" gewählt. */
    DECLINED,
    /** Frist abgelaufen (oder Thread nicht erstellbar), ohne dass bewertet wurde. */
    EXPIRED,
}
