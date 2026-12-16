package de.topicelite.admin_panel.models.fiveMDatabase

/**
 * Ergebnis eines Telefonnummern-Wechsels oder einer Handy-Entfernung
 * (siehe `services/fivem/FiveMPhoneNumberService`).
 *
 * `message` übersetzt der Controller und gibt sie als Flash-Attribut in die UI —
 * die vollständigen Details (Tabellenliste, Fehler) stehen im Server-Log und in der `UserNote`.
 */
data class PhoneChangeResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val oldNumber: String? = null,
    val newNumber: String? = null,
    val affectedRows: Int = 0,
    val tables: Set<String> = emptySet(),
    val backupFileName: String? = null,
)
